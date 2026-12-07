package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.dto.LoginRequest;
import com.haruisland.auth.dto.LoginResponse;
import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.auth.service.IssuedToken;
import com.haruisland.auth.service.LoginService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AccessToken;
import com.haruisland.common.security.AccessTokenVerifier;
import com.haruisland.common.security.JwtClaims;
import com.haruisland.common.security.JwtProperties;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 이메일·비밀번호 로그인 (specs/auth.md).
 *
 * <p>회원은 실제로 커밋되므로 테스트마다 다른 이메일을 쓴다. IP 호출 제한(1분 20회)과 실패 횟수(이메일+IP)에 서로 걸리지 않게 테스트마다 다른
 * IP로 보낸다.
 */
@IntegrationTest
class LoginApiTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String PASSWORD = "password1!";
    private static final String LOGIN_FAILED_MESSAGE = "이메일 또는 비밀번호가 올바르지 않습니다";

    /** BCrypt는 느려서 해시는 한 번만 만든다. */
    private static String passwordHash;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    AccessTokenVerifier accessTokenVerifier;

    @Autowired
    JwtProperties jwtProperties;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    MutableClock clock;

    @Autowired
    LoginService loginService;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    // ---------------------------------------------------------------- 성공

    @Test
    @DisplayName("로그인하면 Access Token과 만료 시각(UTC)을 본문으로, Refresh Token을 HttpOnly 쿠키로 준다")
    void login() throws Exception {
        User user = signedUpUser();
        clock.fixAt(Instant.parse("2026-12-04T03:00:00.123Z"));

        MvcResult result = login(user.getEmail(), PASSWORD, uniqueIp())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessTokenExpiresAt").value("2026-12-04T03:30:00Z"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
                .andReturn();

        AccessToken accessToken = accessTokenVerifier.verify(accessTokenOf(result));
        assertThat(accessToken.userId()).isEqualTo(user.getId());
        assertThat(accessToken.role()).isEqualTo(Role.USER);
        assertThat(accessToken.issuedAt()).isEqualTo(Instant.parse("2026-12-04T03:00:00Z"));
        assertThat(accessToken.expiresAt()).isEqualTo(Instant.parse("2026-12-04T03:30:00Z"));

        String cookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(cookie)
                .startsWith("refresh_token=")
                .contains("; HttpOnly")
                .contains("; Secure")
                .contains("; SameSite=Lax")
                .contains("; Path=/api/auth")
                .contains("; Max-Age=" + Duration.ofDays(14).toSeconds());

        Claims refresh = parse(refreshTokenOf(result));
        assertThat(refresh.getSubject()).isEqualTo(String.valueOf(user.getId()));
        assertThat(refresh.get(JwtClaims.TYPE)).isEqualTo(JwtClaims.TYPE_REFRESH);
        assertThat(refresh.get(JwtClaims.FAMILY_ID)).isEqualTo(accessToken.familyId());
        assertThat(refresh.getExpiration().toInstant()).isEqualTo(Instant.parse("2026-12-18T03:00:00Z"));
    }

    @Test
    @DisplayName("Redis에는 토큰이 아니라 familyId와 jti만 14일 동안 저장한다")
    void storesRefreshTokenIds() throws Exception {
        User user = signedUpUser();

        MvcResult result = login(user.getEmail(), PASSWORD, uniqueIp())
                .andExpect(status().isOk())
                .andReturn();

        Claims refresh = parse(refreshTokenOf(result));
        String key = RefreshTokenStore.key(user.getId());
        assertThat(redisTemplate.opsForHash().entries(key))
                .isEqualTo(Map.of("familyId", refresh.get(JwtClaims.FAMILY_ID), "jti", refresh.getId()));
        assertThat(redisTemplate.getExpire(key, TimeUnit.SECONDS))
                .isBetween(
                        Duration.ofDays(14).toSeconds() - 60,
                        Duration.ofDays(14).toSeconds());
    }

    @Test
    @DisplayName("다시 로그인하면 Redis 값을 통째로 바꾼다 (예전 로그인의 흔적이 남지 않고, 먼저 로그인한 기기는 밀려난다)")
    void secondLoginReplacesRefreshToken() throws Exception {
        User user = signedUpUser();
        String key = RefreshTokenStore.key(user.getId());
        login(user.getEmail(), PASSWORD, uniqueIp()).andExpect(status().isOk());
        String firstFamilyId = (String) redisTemplate.opsForHash().get(key, "familyId");
        // 재발급 기능이 남기는 값. 다음 로그인에서 사라져야 한다.
        redisTemplate.opsForHash().put(key, "prevJti", "old-jti");
        redisTemplate.opsForHash().put(key, "rotatedAt", "1796342400");

        login(user.getEmail(), PASSWORD, uniqueIp()).andExpect(status().isOk());

        Map<Object, Object> stored = redisTemplate.opsForHash().entries(key);
        assertThat(stored).containsOnlyKeys("familyId", "jti");
        assertThat(stored.get("familyId")).isNotEqualTo(firstFamilyId);
    }

    @Test
    @DisplayName("이메일은 대소문자와 앞뒤 공백을 구분하지 않는다")
    void emailIsCaseInsensitive() throws Exception {
        User user = signedUpUser();

        login("  " + user.getEmail().toUpperCase() + " ", PASSWORD, uniqueIp()).andExpect(status().isOk());
    }

    @Test
    @DisplayName("만료되거나 틀린 Access Token이 헤더에 붙어 있어도 로그인할 수 있다")
    void loginIgnoresStaleAccessToken() throws Exception {
        User user = signedUpUser();

        mockMvc.perform(loginRequest(user.getEmail(), PASSWORD, uniqueIp())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- 실패

    @Test
    @DisplayName("틀린 비밀번호와 없는 이메일은 같은 401 LOGIN_FAILED이고 쿠키를 주지 않는다")
    void failsTheSameWayForWrongPasswordAndUnknownEmail() throws Exception {
        User user = signedUpUser();

        for (ResultActions failed : new ResultActions[] {
            login(user.getEmail(), "wrong-password", uniqueIp()), login(uniqueEmail(), PASSWORD, uniqueIp())
        }) {
            failed.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("LOGIN_FAILED"))
                    .andExpect(jsonPath("$.message").value(LOGIN_FAILED_MESSAGE))
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        }
        assertThat(redisTemplate.hasKey(RefreshTokenStore.key(user.getId()))).isFalse();
    }

    @Test
    @DisplayName("72바이트 비밀번호 뒤에 글자를 더 붙이면 401 LOGIN_FAILED (BCrypt는 72바이트 뒤를 잘라 버려서 그대로 비교하면 통과한다)")
    void failsForPasswordOverBcryptLimit() throws Exception {
        String password = "가".repeat(24); // 24자, 72바이트: 가입할 수 있는 가장 긴 비밀번호
        User user = userRepository.saveAndFlush(
                User.signUpWithEmail(uniqueEmail(), passwordEncoder.encode(password), "로그인" + SEQ.incrementAndGet()));

        login(user.getEmail(), password + "a", uniqueIp())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
        login(user.getEmail(), password, uniqueIp()).andExpect(status().isOk());
    }

    @Test
    @DisplayName("가입할 수 있는 비밀번호는 모두 로그인할 수 있다 (이모지가 섞인 64자: 글자 수는 64, UTF-16 단위로는 66)")
    void acceptsEveryPasswordThatSignupAccepts() throws Exception {
        String email = uniqueEmail();
        String password = "a".repeat(62) + "😀😀"; // 64자, 70바이트
        String ip = uniqueIp();
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email, "password", password, "nickname", "로그인" + SEQ.incrementAndGet())))
                        .with(remoteAddr(ip)))
                .andExpect(status().isCreated());

        login(email, password, ip).andExpect(status().isOk());
    }

    @Test
    @DisplayName("가입 규칙에 맞지 않는 값(형식이 틀린 이메일, 제어 문자, 짧은 비밀번호)은 400이나 500이 아니라 401 LOGIN_FAILED")
    void failsForValuesThatCannotBeRegistered() throws Exception {
        User user = signedUpUser();

        for (ResultActions failed : new ResultActions[] {
            login("not-an-email", PASSWORD, uniqueIp()),
            login("a\0@example.com", PASSWORD, uniqueIp()),
            login("한글@example.com", PASSWORD, uniqueIp()),
            login(user.getEmail(), "short", uniqueIp())
        }) {
            failed.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
        }
    }

    @Test
    @DisplayName("이메일이나 비밀번호가 비었거나 너무 길면 400 INVALID_INPUT")
    void rejectsBlankOrOversizedInput() throws Exception {
        login(" ", PASSWORD, uniqueIp())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"));
        login(uniqueEmail(), "", uniqueIp())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"));
        login(uniqueEmail(), "a".repeat(73), uniqueIp())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"));
        login("a".repeat(255), PASSWORD, uniqueIp())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(remoteAddr(uniqueIp())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(2));
    }

    // ---------------------------------------------------------------- 실패 횟수 제한

    @Test
    @DisplayName("같은 이메일과 IP로 5번 틀리면 맞는 비밀번호도 429이고, 다른 IP에서는 로그인할 수 있다")
    void blocksAfterFiveFailures() throws Exception {
        User user = signedUpUser();
        String ip = uniqueIp();

        for (int i = 0; i < 5; i++) {
            // 대소문자만 바꿔도 같은 계정으로 센다.
            String email = i % 2 == 0 ? user.getEmail() : user.getEmail().toUpperCase();
            login(email, "wrong-password", ip).andExpect(status().isUnauthorized());
        }

        login(user.getEmail(), PASSWORD, ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        login(user.getEmail(), PASSWORD, uniqueIp()).andExpect(status().isOk());
    }

    @Test
    @DisplayName("같은 이메일과 IP로 틀린 비밀번호를 동시에 보내도 비밀번호는 5번까지만 비교하고 나머지는 429다")
    void comparesAtMostFiveTimesUnderConcurrency() throws Exception {
        User user = signedUpUser();
        String ip = uniqueIp();
        int requests = 12; // IP 호출 제한(1분 20회)은 컨트롤러에서 세므로, 서비스를 바로 부르는 여기서는 걸리지 않는다
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < requests; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    loginService.login(new LoginRequest(user.getEmail(), "wrong-password"), ip);
                    return "OK";
                } catch (BusinessException e) {
                    return e.getErrorCode().code();
                }
            }));
        }
        start.countDown();
        List<String> codes = new ArrayList<>();
        for (Future<String> result : results) {
            codes.add(result.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertThat(codes.stream().filter("LOGIN_FAILED"::equals).count())
                .as("비밀번호를 비교한 요청")
                .isEqualTo(5);
        assertThat(codes.stream().filter("TOO_MANY_REQUESTS"::equals).count()).isEqualTo(requests - 5);
        login(user.getEmail(), PASSWORD, ip).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("없는 이메일도 똑같이 세어서, 차단 여부로 가입 여부를 알 수 없다")
    void countsFailuresForUnknownEmail() throws Exception {
        String email = uniqueEmail();
        String ip = uniqueIp();

        for (int i = 0; i < 5; i++) {
            login(email, PASSWORD, ip).andExpect(status().isUnauthorized());
        }

        login(email, PASSWORD, ip).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("로그인에 성공하면 실패 횟수를 지운다")
    void successClearsFailures() throws Exception {
        User user = signedUpUser();
        String ip = uniqueIp();

        for (int i = 0; i < 4; i++) {
            login(user.getEmail(), "wrong-password", ip).andExpect(status().isUnauthorized());
        }
        login(user.getEmail(), PASSWORD, ip).andExpect(status().isOk());
        for (int i = 0; i < 4; i++) {
            login(user.getEmail(), "wrong-password", ip).andExpect(status().isUnauthorized());
        }

        login(user.getEmail(), PASSWORD, ip).andExpect(status().isOk());
    }

    @Test
    @DisplayName("같은 IP에서 1분에 20번까지만 부를 수 있다 (입력값이 틀린 요청도 센다)")
    void limitsCallsPerIp() throws Exception {
        String ip = uniqueIp();

        for (int i = 0; i < 20; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}")
                            .with(remoteAddr(ip)))
                    .andExpect(status().isBadRequest());
        }

        login(uniqueEmail(), PASSWORD, ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
    }

    // ---------------------------------------------------------------- 정지

    @Test
    @DisplayName("정지된 계정은 비밀번호가 맞을 때만 403 ACCOUNT_SUSPENDED와 정지 기한을 알려 준다")
    void rejectsSuspendedUser() throws Exception {
        User user = signedUpUser();
        clock.fixAt(Instant.parse("2026-12-04T03:00:00Z"));
        suspend(user, Instant.parse("2026-12-11T00:00:00Z"));
        String ip = uniqueIp();

        login(user.getEmail(), "wrong-password", ip)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
        login(user.getEmail(), PASSWORD, ip)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"))
                .andExpect(jsonPath("$.message").value("이용이 정지된 계정입니다 (2026년 12월 11일 09:00까지)"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        assertThat(redisTemplate.hasKey(RefreshTokenStore.key(user.getId()))).isFalse();
    }

    @Test
    @DisplayName("기한 없는 정지는 기한 없이 403 ACCOUNT_SUSPENDED")
    void rejectsIndefinitelySuspendedUser() throws Exception {
        User user = signedUpUser();
        suspend(user, null);

        login(user.getEmail(), PASSWORD, uniqueIp())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("이용이 정지된 계정입니다"));
    }

    @Test
    @DisplayName("정지 기한이 지났으면 로그인되고, 계정은 ACTIVE로 돌아간다")
    void liftsExpiredSuspension() throws Exception {
        User user = signedUpUser();
        Instant until = Instant.parse("2026-12-04T03:00:00Z");
        suspend(user, until);

        clock.fixAt(until.minusSeconds(1));
        login(user.getEmail(), PASSWORD, uniqueIp()).andExpect(status().isForbidden());

        clock.fixAt(until);
        login(user.getEmail(), PASSWORD, uniqueIp()).andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForMap("SELECT status, suspended_until FROM users WHERE id = ?", user.getId()))
                .containsEntry("status", "ACTIVE")
                .containsEntry("suspended_until", null);
    }

    // ---------------------------------------------------------------- 로그

    @Test
    @DisplayName("요청과 응답을 문자열로 바꿔도 비밀번호, 이메일, 토큰이 보이지 않는다")
    void hidesSecretsInToString() {
        assertThat(new LoginRequest("minsu@example.com", "password1!").toString())
                .doesNotContain("minsu")
                .doesNotContain("password1!");
        assertThat(new LoginResponse("header.payload.signature", Instant.EPOCH).toString())
                .doesNotContain("payload");
        assertThat(new IssuedToken("header.payload.signature", Instant.EPOCH).toString())
                .doesNotContain("payload");
    }

    // ---------------------------------------------------------------- 도우미

    private User signedUpUser() {
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        int n = SEQ.incrementAndGet();
        return userRepository.saveAndFlush(User.signUpWithEmail(uniqueEmail(), passwordHash, "로그인" + n));
    }

    private void suspend(User user, Instant until) {
        jdbcTemplate.update(
                "UPDATE users SET status = 'SUSPENDED', suspended_until = ? WHERE id = ?",
                until == null ? null : Timestamp.from(until),
                user.getId());
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return mockMvc.perform(loginRequest(email, password, ip));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder loginRequest(
            String email, String password, String ip) {
        String body = objectMapper.writeValueAsString(Map.of("email", email, "password", password));
        return post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(remoteAddr(ip));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor remoteAddr(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private String accessTokenOf(MvcResult result) throws Exception {
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return body.get("accessToken").asString();
    }

    private static String refreshTokenOf(MvcResult result) {
        String cookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        return cookie.substring("refresh_token=".length(), cookie.indexOf(';'));
    }

    private Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(jwtProperties.signingKey())
                .clock(() -> java.util.Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private static String uniqueEmail() {
        return "login" + SEQ.incrementAndGet() + "@example.com";
    }

    private static String uniqueIp() {
        int n = SEQ.incrementAndGet();
        return "10.2." + (n / 250) + "." + (n % 250 + 1);
    }
}
