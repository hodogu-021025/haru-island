package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.security.AccessToken;
import com.haruisland.common.security.AccessTokenVerifier;
import com.haruisland.common.security.JwtClaims;
import com.haruisland.common.security.JwtProperties;
import com.haruisland.common.security.Role;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import com.haruisland.world.WorldFacade;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.http.Cookie;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Access Token 재발급과 로그아웃 (specs/auth.md "재발급", "로그아웃").
 *
 * <p>회원은 실제로 커밋되므로 테스트마다 새 회원과 다른 IP(로그인 호출 제한)를 쓴다. 회원 번호를 고정하지 않아 다른 테스트와 겹치지 않는다.
 */
@IntegrationTest
class TokenRefreshApiTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String PASSWORD = "password1!";
    private static final String ORIGIN = "http://localhost:5173";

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

    @MockitoBean
    WorldFacade worldFacade;

    private Instant now;

    @BeforeEach
    void fixClock() {
        now = Instant.parse("2026-12-08T03:00:00Z");
        clock.fixAt(now);
    }

    /** 이 테스트가 만든 회원. 실제로 커밋하므로 끝나면 회원과 Redis 로그인 기록을 직접 지운다. */
    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        clock.reset();
        for (Long id : createdUserIds) {
            redisTemplate.delete(RefreshTokenStore.key(id));
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", id);
        }
        createdUserIds.clear();
    }

    // ---------------------------------------------------------------- 재발급

    @Test
    @DisplayName("재발급하면 새 Access Token과 새 Refresh Token을 주고, Redis의 jti를 바꾸며 직전 jti와 바꾼 시각을 남긴다")
    void refreshRotates() throws Exception {
        User user = signedUpUser();
        String loginCookie = refreshTokenOf(login(user));
        Claims before = parse(loginCookie);
        advance(Duration.ofMinutes(28));

        MvcResult result = refresh(loginCookie)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessTokenExpiresAt").value("2026-12-08T03:58:00Z"))
                .andReturn();

        AccessToken access = accessTokenVerifier.verify(accessTokenOf(result));
        assertThat(access.userId()).isEqualTo(user.getId());
        assertThat(access.role()).isEqualTo(Role.USER);
        assertThat(access.familyId()).isEqualTo(before.get(JwtClaims.FAMILY_ID));

        String newCookie = refreshTokenOf(result);
        Claims after = parse(newCookie);
        assertThat(after.get(JwtClaims.FAMILY_ID)).isEqualTo(before.get(JwtClaims.FAMILY_ID));
        assertThat(after.getId()).isNotEqualTo(before.getId());
        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("; HttpOnly")
                .contains("; Path=/api/auth")
                .contains("; Max-Age=" + Duration.ofDays(14).toSeconds());

        assertThat(redisTemplate.opsForHash().entries(RefreshTokenStore.key(user.getId())))
                .containsEntry("familyId", before.get(JwtClaims.FAMILY_ID))
                .containsEntry("jti", after.getId())
                .containsEntry("prevJti", before.getId())
                .containsEntry("rotatedAt", String.valueOf(now.toEpochMilli()));
        assertThat(redisTemplate.getExpire(RefreshTokenStore.key(user.getId()), TimeUnit.SECONDS))
                .isBetween(
                        Duration.ofDays(14).toSeconds() - 60,
                        Duration.ofDays(14).toSeconds());
    }

    @Test
    @DisplayName("바뀐 뒤 10초 안에 직전 토큰이 오면(동시 재발급, 응답을 잃고 다시 보냄) 바꾸지 않고, 지금 유효한 토큰으로 쿠키를 다시 준다")
    void previousTokenWithinGraceGetsCurrentToken() throws Exception {
        User user = signedUpUser();
        String oldCookie = refreshTokenOf(login(user));
        String newCookie =
                refreshTokenOf(refresh(oldCookie).andExpect(status().isOk()).andReturn());
        Map<Object, Object> stored = redisTemplate.opsForHash().entries(RefreshTokenStore.key(user.getId()));
        advance(Duration.ofSeconds(10));

        MvcResult result = refresh(oldCookie).andExpect(status().isOk()).andReturn();

        assertThat(accessTokenVerifier.verify(accessTokenOf(result)).userId()).isEqualTo(user.getId());
        assertThat(parse(refreshTokenOf(result)).getId())
                .isEqualTo(parse(newCookie).getId());
        assertThat(redisTemplate.opsForHash().entries(RefreshTokenStore.key(user.getId())))
                .isEqualTo(stored);
    }

    @Test
    @DisplayName("바꾼 응답을 받지 못하고 10초 안에 다시 보낸 브라우저는 다시 받은 쿠키로 다음 재발급도 정상이다 (재사용으로 몰리지 않음)")
    void lostResponseThenRetryKeepsLogin() throws Exception {
        User user = signedUpUser();
        String oldCookie = refreshTokenOf(login(user));
        refresh(oldCookie).andExpect(status().isOk()); // 이 응답을 브라우저가 받지 못했다고 본다
        advance(Duration.ofSeconds(3));
        String retried =
                refreshTokenOf(refresh(oldCookie).andExpect(status().isOk()).andReturn());

        advance(Duration.ofMinutes(28));
        refresh(retried).andExpect(status().isOk());
        verify(worldFacade, never()).disconnect(user.getId(), WsCloseReason.LOGGED_OUT);
    }

    @Test
    @DisplayName("10초 안에 두 번 바뀐 뒤(J0→J1→J2) 맨 처음 토큰이 오면 직전 토큰이 아니라 재사용이다")
    void tokenOlderThanPreviousIsReuse() throws Exception {
        User user = signedUpUser();
        String j0 = refreshTokenOf(login(user));
        String j1 = refreshTokenOf(refresh(j0).andExpect(status().isOk()).andReturn());
        advance(Duration.ofSeconds(1));
        refresh(j1).andExpect(status().isOk());
        advance(Duration.ofSeconds(1));

        refresh(j0)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_REUSED"));
        assertThat(redisTemplate.hasKey(RefreshTokenStore.key(user.getId()))).isFalse();
    }

    @Test
    @DisplayName("10초가 지나 예전 토큰이 다시 오면 재사용(탈취 의심): 401 REFRESH_TOKEN_REUSED, 로그인 기록 삭제, 실시간 연결 끊기, 쿠키 지우기")
    void reusedTokenRevokesLogin() throws Exception {
        User user = signedUpUser();
        String oldCookie = refreshTokenOf(login(user));
        String newCookie =
                refreshTokenOf(refresh(oldCookie).andExpect(status().isOk()).andReturn());
        advance(Duration.ofSeconds(11));

        refresh(oldCookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_REUSED"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));

        assertThat(redisTemplate.hasKey(RefreshTokenStore.key(user.getId()))).isFalse();
        verify(worldFacade).disconnect(user.getId(), WsCloseReason.LOGGED_OUT);
        // 정상 사용자의 새 토큰도 함께 무효가 된다 (누가 진짜인지 알 수 없으므로 둘 다 다시 로그인).
        refresh(newCookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));
    }

    @Test
    @DisplayName("다른 기기에서 다시 로그인한 뒤 밀려난 기기가 재발급하면 401 REFRESH_TOKEN_INVALID이고, 새 기기의 로그인은 그대로 둔다")
    void pushedOutDeviceCannotRefresh() throws Exception {
        User user = signedUpUser();
        String firstDevice = refreshTokenOf(login(user));
        String secondDevice = refreshTokenOf(login(user));

        refresh(firstDevice)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));

        assertThat(redisTemplate.opsForHash().get(RefreshTokenStore.key(user.getId()), "familyId"))
                .isEqualTo(parse(secondDevice).get(JwtClaims.FAMILY_ID));
        verify(worldFacade, never()).disconnect(user.getId(), WsCloseReason.LOGGED_OUT);
        refresh(secondDevice).andExpect(status().isOk());
    }

    @Test
    @DisplayName("쿠키가 없거나, 틀렸거나, Access Token이거나, 만료됐으면 401 REFRESH_TOKEN_INVALID")
    void invalidRefreshTokens() throws Exception {
        User user = signedUpUser();
        MvcResult login = login(user);
        String cookie = refreshTokenOf(login);

        mockMvc.perform(post("/api/auth/refresh").header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));
        refresh("not-a-jwt")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));
        refresh(withTamperedSignature(cookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));
        // 같은 키로 서명한 Access Token을 쿠키에 넣어도 Refresh Token으로 받지 않는다.
        refresh(accessTokenOf(login))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));

        advance(Duration.ofDays(14).plusSeconds(1));
        refresh(cookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));
    }

    @Test
    @DisplayName("Access Token의 권한은 예전 토큰에서 복사하지 않고 DB에서 다시 읽는다")
    void roleIsReadFromDatabase() throws Exception {
        User user = signedUpUser();
        String cookie = refreshTokenOf(login(user));
        jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", user.getId());

        MvcResult result = refresh(cookie).andExpect(status().isOk()).andReturn();

        assertThat(accessTokenVerifier.verify(accessTokenOf(result)).role()).isEqualTo(Role.ADMIN);
    }

    @Test
    @DisplayName("정지 중이면 403 ACCOUNT_SUSPENDED이고 토큰을 바꾸지 않는다. 기한이 지났으면 정지를 풀고 재발급한다")
    void suspendedAccount() throws Exception {
        User user = signedUpUser();
        String cookie = refreshTokenOf(login(user));
        Map<Object, Object> stored = redisTemplate.opsForHash().entries(RefreshTokenStore.key(user.getId()));
        suspend(user, now.plus(Duration.ofDays(1)));

        refresh(cookie)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        assertThat(redisTemplate.opsForHash().entries(RefreshTokenStore.key(user.getId())))
                .isEqualTo(stored);

        advance(Duration.ofDays(1));
        refresh(cookie).andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, user.getId()))
                .isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("탈퇴한 회원은 Redis에 기록이 남아 있어도 401 REFRESH_TOKEN_INVALID")
    void withdrawnAccount() throws Exception {
        User user = signedUpUser();
        String cookie = refreshTokenOf(login(user));
        jdbcTemplate.update(
                "UPDATE users SET status = 'WITHDRAWN', email = NULL, password_hash = NULL, nickname = NULL,"
                        + " withdrawn_at = now() WHERE id = ?",
                user.getId());

        refresh(cookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));
    }

    @Test
    @DisplayName("같은 쿠키로 두 탭이 동시에 재발급해도 둘 다 성공하고, 토큰은 한 번만 바뀌며 둘 다 같은 새 토큰을 받는다")
    void concurrentRefreshes() throws Exception {
        User user = signedUpUser();
        String cookie = refreshTokenOf(login(user));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<MvcResult>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return refresh(cookie).andReturn();
                }));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            List<String> jtis = new ArrayList<>();
            for (Future<MvcResult> future : results) {
                MvcResult result = future.get(10, TimeUnit.SECONDS);
                assertThat(result.getResponse().getStatus()).isEqualTo(200);
                jtis.add(parse(refreshTokenOf(result)).getId());
            }
            // 한 요청이 바꾸고 다른 요청은 유예로 같은 토큰을 받는다: 둘 다 지금 유효한 jti 하나를 받는다.
            assertThat(jtis.get(0)).isEqualTo(jtis.get(1));
            assertThat(redisTemplate.opsForHash().get(RefreshTokenStore.key(user.getId()), "jti"))
                    .isEqualTo(jtis.get(0));
        } finally {
            executor.shutdownNow();
        }
    }

    // ---------------------------------------------------------------- 로그아웃

    @Test
    @DisplayName("로그아웃하면 로그인 기록을 지우고 실시간 연결을 끊고 쿠키를 지운다. 그 쿠키로는 더 재발급할 수 없다")
    void logout() throws Exception {
        User user = signedUpUser();
        String cookie = refreshTokenOf(login(user));

        logout(cookie)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")))
                .andExpect(header().string(
                                HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Path=/api/auth")));

        assertThat(redisTemplate.hasKey(RefreshTokenStore.key(user.getId()))).isFalse();
        verify(worldFacade).disconnect(user.getId(), WsCloseReason.LOGGED_OUT);
        refresh(cookie)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));
    }

    @Test
    @DisplayName("밀려난 기기에서 로그아웃해도 새 기기의 로그인은 지우지 않는다 (200)")
    void logoutFromPushedOutDeviceKeepsCurrentLogin() throws Exception {
        User user = signedUpUser();
        String firstDevice = refreshTokenOf(login(user));
        String secondDevice = refreshTokenOf(login(user));

        logout(firstDevice).andExpect(status().isOk());

        assertThat(redisTemplate.opsForHash().get(RefreshTokenStore.key(user.getId()), "familyId"))
                .isEqualTo(parse(secondDevice).get(JwtClaims.FAMILY_ID));
        verify(worldFacade, never()).disconnect(user.getId(), WsCloseReason.LOGGED_OUT);
        refresh(secondDevice).andExpect(status().isOk());
    }

    @Test
    @DisplayName("만료된 쿠키로도 지금 로그인의 기록을 지울 수 있고, 쿠키가 없거나 틀려도 200")
    void logoutAlwaysSucceeds() throws Exception {
        User user = signedUpUser();
        String cookie = refreshTokenOf(login(user));
        advance(Duration.ofDays(15));

        logout(cookie).andExpect(status().isOk());
        assertThat(redisTemplate.hasKey(RefreshTokenStore.key(user.getId()))).isFalse();

        mockMvc.perform(post("/api/auth/logout").header(HttpHeaders.ORIGIN, ORIGIN))
                .andExpect(status().isOk());
        logout("not-a-jwt").andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- Origin

    @Test
    @DisplayName("재발급·로그아웃은 Origin이 없으면 403 INVALID_ORIGIN, 허용 목록 밖이면 CORS가 403으로 막고, 아무것도 바꾸지 않는다")
    void rejectsForeignOrigin() throws Exception {
        User user = signedUpUser();
        String cookie = refreshTokenOf(login(user));
        Map<Object, Object> stored = redisTemplate.opsForHash().entries(RefreshTokenStore.key(user.getId()));

        for (String path : List.of("/api/auth/refresh", "/api/auth/logout")) {
            mockMvc.perform(post(path).cookie(new Cookie("refresh_token", cookie)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("INVALID_ORIGIN"));
            // 샌드박스 iframe 등이 보내는 "null" Origin도 허용 목록 밖이다.
            mockMvc.perform(post(path)
                            .cookie(new Cookie("refresh_token", cookie))
                            .header(HttpHeaders.ORIGIN, "null"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post(path)
                            .cookie(new Cookie("refresh_token", cookie))
                            .header(HttpHeaders.ORIGIN, "https://evil.example"))
                    // 허용 목록 밖의 Origin은 이 검사보다 앞의 CORS 필터가 먼저 403으로 막는다 (본문 없음).
                    .andExpect(status().isForbidden());
        }
        assertThat(redisTemplate.opsForHash().entries(RefreshTokenStore.key(user.getId())))
                .isEqualTo(stored);
    }

    // ---------------------------------------------------------------- 도우미

    private User signedUpUser() {
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        int n = SEQ.incrementAndGet();
        User user = userRepository.saveAndFlush(User.signUpWithEmail(
                "refresh" + n + "-" + System.nanoTime() + "@example.com", passwordHash, "재발급" + n));
        createdUserIds.add(user.getId());
        return user;
    }

    private void advance(Duration duration) {
        now = now.plus(duration);
        clock.fixAt(now);
    }

    private void suspend(User user, Instant until) {
        jdbcTemplate.update(
                "UPDATE users SET status = 'SUSPENDED', suspended_until = ? WHERE id = ?",
                Timestamp.from(until),
                user.getId());
    }

    private MvcResult login(User user) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("email", user.getEmail(), "password", PASSWORD));
        int n = SEQ.incrementAndGet();
        String ip = "10.3." + (n / 250) + "." + (n % 250 + 1);
        return mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        }))
                .andExpect(status().isOk())
                .andReturn();
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(withCookie(post("/api/auth/refresh"), refreshToken));
    }

    private ResultActions logout(String refreshToken) throws Exception {
        return mockMvc.perform(withCookie(post("/api/auth/logout"), refreshToken));
    }

    private static MockHttpServletRequestBuilder withCookie(
            MockHttpServletRequestBuilder request, String refreshToken) {
        return request.header(HttpHeaders.ORIGIN, ORIGIN).cookie(new Cookie("refresh_token", refreshToken));
    }

    private String accessTokenOf(MvcResult result) throws Exception {
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return body.get("accessToken").asString();
    }

    /**
     * 서명 첫 글자를 다른 글자로 바꾼 토큰. 서명 끝 글자는 base64url의 쓰이지 않는 아래 비트가 있어
     * 바꿔도 같은 서명으로 풀릴 수 있지만, 첫 글자의 6비트는 모두 서명 첫 바이트에 쓰여 반드시 달라진다.
     */
    private static String withTamperedSignature(String token) {
        int signatureStart = token.lastIndexOf('.') + 1;
        char replacement = token.charAt(signatureStart) == 'A' ? 'B' : 'A';
        return token.substring(0, signatureStart) + replacement + token.substring(signatureStart + 1);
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
}
