package com.haruisland.common.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicLong;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Access Token으로 로그인한 요청을 알아보는지 (specs/auth.md, specs/errors.md의 인증 쪽 에러 코드).
 *
 * <p>로그인이 필요한 테스트용 API(/api/_probe/param)를 부른다. 회원 번호는 테스트마다 다르게 써서 Redis 키가 겹치지 않게 한다. 토큰은
 * 여기서 직접 만든다 (common의 테스트가 로그인 기능에 기대지 않게). 로그인이 발급한 토큰이 통과하는지는 LoginApiTest와 MeApiTest가 확인한다.
 */
@IntegrationTest
class JwtAuthenticationFilterTest {

    private static final AtomicLong USER_IDS = new AtomicLong(910_000);
    private static final Instant NOW = Instant.parse("2026-12-04T03:00:00Z");
    private static final String PROTECTED = "/api/_probe/param?size=1";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtProperties jwtProperties;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    MutableClock clock;

    long userId;

    @BeforeEach
    void setUp() {
        userId = USER_IDS.incrementAndGet();
        clock.fixAt(NOW);
    }

    @AfterEach
    void tearDown() {
        clock.reset();
        redisTemplate.delete(SecurityRedisKeys.suspended(userId));
        redisTemplate.delete(SecurityRedisKeys.tokenRevokedBefore(userId));
    }

    // ---------------------------------------------------------------- 토큰 확인

    @Test
    @DisplayName("유효한 Access Token이면 로그인한 요청으로 통과한다")
    void acceptsValidToken() throws Exception {
        call(accessToken(Role.USER))
                .andExpect(status().isOk())
                .andExpect(content().string("ok 1"));
    }

    @Test
    @DisplayName("토큰이 없거나 Bearer 형식이 아니면 401 ACCESS_TOKEN_INVALID")
    void rejectsMissingToken() throws Exception {
        mockMvc.perform(get(PROTECTED)).andExpect(status().isUnauthorized()).andExpect(code("ACCESS_TOKEN_INVALID"));
        mockMvc.perform(get(PROTECTED).header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz"))
                .andExpect(status().isUnauthorized())
                .andExpect(code("ACCESS_TOKEN_INVALID"));
        mockMvc.perform(get(PROTECTED).header(HttpHeaders.AUTHORIZATION, "Bearer "))
                .andExpect(status().isUnauthorized())
                .andExpect(code("ACCESS_TOKEN_INVALID"));
    }

    @Test
    @DisplayName("형식이 틀렸거나 서명이 맞지 않는 토큰은 401 ACCESS_TOKEN_INVALID")
    void rejectsForgedToken() throws Exception {
        String valid = accessToken(Role.USER);
        String otherKey = claims(JwtClaims.TYPE_ACCESS, "ADMIN")
                .signWith(new SecretKeySpec(
                        "another-secret-key-0123456789-abcdef".getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .compact();
        String unsigned = claims(JwtClaims.TYPE_ACCESS, "ADMIN").compact();
        // 내용(권한)만 바꾸고 서명은 그대로 둔 토큰
        String[] parts = valid.split("\\.");
        String tampered = parts[0] + "." + parts[1].substring(0, parts[1].length() - 2) + "AA." + parts[2];

        for (String token : new String[] {"not-a-jwt", "a.b.c", otherKey, unsigned, tampered}) {
            call(token).andExpect(status().isUnauthorized()).andExpect(code("ACCESS_TOKEN_INVALID"));
        }
    }

    @Test
    @DisplayName("서명이 맞아도 Access Token이 아니면 401 ACCESS_TOKEN_INVALID (Refresh Token, 필요한 값이 빠졌거나 틀린 토큰)")
    void rejectsOtherKindsOfToken() throws Exception {
        String refreshToken = sign(claims(JwtClaims.TYPE_REFRESH, null).id("jti"));
        String withoutRole = sign(claims(JwtClaims.TYPE_ACCESS, null));
        String unknownRole = sign(claims(JwtClaims.TYPE_ACCESS, "OWNER"));
        String withoutFamilyId = sign(claims(JwtClaims.TYPE_ACCESS, "USER").claim(JwtClaims.FAMILY_ID, null));
        String withoutIssuedAt = sign(claims(JwtClaims.TYPE_ACCESS, "USER").issuedAt(null));
        String textUserId = sign(claims(JwtClaims.TYPE_ACCESS, "USER").subject("minsu"));
        // 만료 시각이 없는 토큰은 영원히 유효하다.
        String withoutExpiration = sign(claims(JwtClaims.TYPE_ACCESS, "USER").expiration(null));

        for (String token : new String[] {
            refreshToken, withoutRole, unknownRole, withoutFamilyId, withoutIssuedAt, textUserId, withoutExpiration
        }) {
            call(token).andExpect(status().isUnauthorized()).andExpect(code("ACCESS_TOKEN_INVALID"));
        }
    }

    @Test
    @DisplayName("만료된 Refresh Token을 Access Token 자리에 보내면 '만료'가 아니라 401 ACCESS_TOKEN_INVALID (재발급으로 풀리지 않는다)")
    void rejectsExpiredRefreshTokenAsInvalid() throws Exception {
        String refreshToken = sign(claims(JwtClaims.TYPE_REFRESH, null).id("jti"));

        clock.fixAt(NOW.plusSeconds(601));

        call(refreshToken).andExpect(status().isUnauthorized()).andExpect(code("ACCESS_TOKEN_INVALID"));
    }

    @Test
    @DisplayName("30분이 지나면 401 ACCESS_TOKEN_EXPIRED (프론트가 재발급하는 유일한 경우)")
    void rejectsExpiredToken() throws Exception {
        String token = accessToken(Role.USER);
        Duration ttl = jwtProperties.accessTokenTtl();

        clock.fixAt(NOW.plus(ttl).minusSeconds(1));
        call(token).andExpect(status().isOk());

        clock.fixAt(NOW.plus(ttl).plusSeconds(1));
        call(token).andExpect(status().isUnauthorized()).andExpect(code("ACCESS_TOKEN_EXPIRED"));
    }

    // ---------------------------------------------------------------- 정지 · 강제 로그아웃

    @Test
    @DisplayName("정지 표시가 있으면 403 ACCOUNT_SUSPENDED이고 문구에 정지 기한(한국 시각)이 들어간다")
    void rejectsSuspendedUser() throws Exception {
        String token = accessToken(Role.USER);
        redisTemplate.opsForValue().set(SecurityRedisKeys.suspended(userId), "2026-12-11T00:00:00Z");

        call(token)
                .andExpect(status().isForbidden())
                .andExpect(code("ACCOUNT_SUSPENDED"))
                .andExpect(jsonPath("$.message").value("이용이 정지된 계정입니다 (2026년 12월 11일 09:00까지)"));
    }

    @Test
    @DisplayName("기한이 지난 정지 표시는 무시한다 (로그인이 정지를 푸는 기준과 같다: 기한이 지금과 같거나 이전)")
    void ignoresExpiredSuspensionMark() throws Exception {
        String token = accessToken(Role.USER);
        String key = SecurityRedisKeys.suspended(userId);

        redisTemplate.opsForValue().set(key, NOW.plusSeconds(1).toString());
        call(token).andExpect(status().isForbidden()).andExpect(code("ACCOUNT_SUSPENDED"));

        redisTemplate.opsForValue().set(key, NOW.toString());
        call(token).andExpect(status().isOk());

        redisTemplate.opsForValue().set(key, NOW.minusSeconds(60).toString());
        call(token).andExpect(status().isOk());
    }

    @Test
    @DisplayName("정지 표시의 값이 시각이 아니면(기한 없는 정지) 기한 없이 403 ACCOUNT_SUSPENDED")
    void rejectsIndefinitelySuspendedUser() throws Exception {
        String token = accessToken(Role.USER);
        redisTemplate.opsForValue().set(SecurityRedisKeys.suspended(userId), "permanent");

        call(token)
                .andExpect(status().isForbidden())
                .andExpect(code("ACCOUNT_SUSPENDED"))
                .andExpect(jsonPath("$.message").value("이용이 정지된 계정입니다"));
    }

    @Test
    @DisplayName("강제 로그아웃 시각 이전이나 같은 초에 발급된 토큰은 401 ACCESS_TOKEN_INVALID, 그 뒤에 발급된 토큰은 통과")
    void rejectsTokenIssuedBeforeRevocation() throws Exception {
        String token = accessToken(Role.USER);
        String key = SecurityRedisKeys.tokenRevokedBefore(userId);
        long issuedAt = NOW.getEpochSecond();

        redisTemplate.opsForValue().set(key, String.valueOf(issuedAt + 60));
        call(token).andExpect(status().isUnauthorized()).andExpect(code("ACCESS_TOKEN_INVALID"));

        redisTemplate.opsForValue().set(key, String.valueOf(issuedAt));
        call(token).andExpect(status().isUnauthorized()).andExpect(code("ACCESS_TOKEN_INVALID"));

        redisTemplate.opsForValue().set(key, String.valueOf(issuedAt - 1));
        call(token).andExpect(status().isOk());
    }

    @Test
    @DisplayName("강제 로그아웃 시각이 숫자가 아니면 막는다")
    void rejectsWhenRevocationValueIsBroken() throws Exception {
        String token = accessToken(Role.USER);
        redisTemplate.opsForValue().set(SecurityRedisKeys.tokenRevokedBefore(userId), "2026-12-04T03:00:00Z");

        call(token).andExpect(status().isUnauthorized()).andExpect(code("ACCESS_TOKEN_INVALID"));
    }

    // ---------------------------------------------------------------- 경로 규칙

    @Test
    @DisplayName("관리자 경로는 USER 토큰이면 403 ACCESS_DENIED, ADMIN 토큰이면 통과한다")
    void adminPathRequiresAdminRole() throws Exception {
        mockMvc.perform(get("/api/admin/anything")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken(Role.USER)))
                .andExpect(status().isForbidden())
                .andExpect(code("ACCESS_DENIED"));
        // 아직 관리자 API가 없어서, 보안을 통과하면 404가 난다.
        mockMvc.perform(get("/api/admin/anything")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken(Role.ADMIN)))
                .andExpect(status().isNotFound())
                .andExpect(code("NOT_FOUND"));
    }

    @Test
    @DisplayName("로그인 없이 부르는 API는 만료되거나 틀린 토큰이 붙어 있어도 막지 않는다")
    void publicPathIgnoresBadToken() throws Exception {
        String expired = accessToken(Role.USER);
        clock.fixAt(NOW.plus(jwtProperties.accessTokenTtl()).plusSeconds(1));

        for (String token : new String[] {expired, "not-a-jwt"}) {
            mockMvc.perform(get("/api/auth/check-nickname")
                            .param("nickname", "하루")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .with(request -> {
                                request.setRemoteAddr("10.9.0." + (userId % 250 + 1));
                                return request;
                            }))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @WithAuthUser
    @DisplayName("테스트용 @WithAuthUser는 토큰 없이도 로그인한 요청이 되고, 틀린 토큰을 함께 보내면 401")
    void withAuthUserStillWorks() throws Exception {
        mockMvc.perform(get(PROTECTED)).andExpect(status().isOk());
        call("not-a-jwt").andExpect(status().isUnauthorized()).andExpect(code("ACCESS_TOKEN_INVALID"));
    }

    // ---------------------------------------------------------------- 도우미

    /** 지금 발급해서 설정된 수명(30분) 뒤에 만료되는 Access Token. */
    private String accessToken(Role role) {
        return sign(claims(JwtClaims.TYPE_ACCESS, role.name())
                .expiration(Date.from(NOW.plus(jwtProperties.accessTokenTtl()))));
    }

    /** 우리 토큰과 같은 모양의 내용. 기본 만료는 10분 뒤. role이 null이면 권한을 넣지 않는다. */
    private JwtBuilder claims(String type, String role) {
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim(JwtClaims.TYPE, type)
                .claim(JwtClaims.ROLE, role)
                .claim(JwtClaims.FAMILY_ID, "family")
                .issuedAt(Date.from(NOW))
                .expiration(Date.from(NOW.plusSeconds(600)));
    }

    private String sign(JwtBuilder builder) {
        return builder.signWith(jwtProperties.signingKey(), Jwts.SIG.HS256).compact();
    }

    private ResultActions call(String token) throws Exception {
        return mockMvc.perform(get(PROTECTED).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private static org.springframework.test.web.servlet.ResultMatcher code(String code) {
        return jsonPath("$.code").value(code);
    }
}
