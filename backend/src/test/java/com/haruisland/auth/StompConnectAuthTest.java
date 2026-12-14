package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.auth.service.TokenIssuer;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.SecurityRedisKeys;
import com.haruisland.common.websocket.StompConnectRejectedException;
import com.haruisland.common.websocket.StompTokenVerifier;
import com.haruisland.common.websocket.StompTokenVerifier.VerifiedToken;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * WebSocket CONNECT의 토큰 확인 (specs/world.md의 연결 인증). 로그인 기능의 실제 검증기와 Redis를 쓴다.
 *
 * <p>토큰과 Redis의 로그인 기록은 로그인 API가 쓰는 {@link TokenIssuer}·{@link RefreshTokenStore}로 직접 만든다 (회원 가입·BCrypt·IP
 * 호출 제한을 거치지 않게). 회원 번호는 테스트마다 다르게 써서 Redis 키가 겹치지 않게 한다.
 */
@IntegrationTest
class StompConnectAuthTest {

    private static final AtomicLong USER_IDS = new AtomicLong(920_000);
    private static final Instant NOW = Instant.parse("2026-12-04T03:00:00Z");
    private static final String ALLOWED_ORIGIN = "http://localhost:5173";
    private static final long TIMEOUT_SECONDS = 5;

    @Autowired
    StompTokenVerifier verifier;

    @Autowired
    TokenIssuer tokenIssuer;

    @Autowired
    RefreshTokenStore refreshTokenStore;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    MutableClock clock;

    @LocalServerPort
    int port;

    long userId;

    @BeforeEach
    void setUp() {
        userId = USER_IDS.incrementAndGet();
    }

    @AfterEach
    void tearDown() {
        clock.reset();
        redisTemplate.delete(RefreshTokenStore.key(userId));
        redisTemplate.delete(SecurityRedisKeys.suspended(userId));
        redisTemplate.delete(SecurityRedisKeys.tokenRevokedBefore(userId));
    }

    // ---------------------------------------------------------------- 검증기

    @Test
    @DisplayName("지금 로그인의 Access Token이면 누구인지와 토큰 만료 시각을 돌려준다")
    void acceptsCurrentLoginsToken() {
        clock.fixAt(NOW);
        String token = loginAndIssue(Role.ADMIN);

        VerifiedToken verified = verifier.verify(token);

        assertThat(verified.user().userId()).isEqualTo(userId);
        assertThat(verified.user().role()).isEqualTo(Role.ADMIN);
        assertThat(verified.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
    }

    @Test
    @DisplayName("만료된 토큰은 TOKEN_EXPIRED")
    void rejectsExpiredToken() {
        clock.fixAt(NOW);
        String token = loginAndIssue(Role.USER);
        clock.fixAt(NOW.plus(Duration.ofMinutes(31)));

        assertRejected(token, WsCloseReason.TOKEN_EXPIRED);
    }

    @Test
    @DisplayName("형식이 틀렸거나 Access Token이 아닌 토큰(Refresh Token)은 TOKEN_INVALID")
    void rejectsInvalidToken() {
        String familyId = login();
        String refreshToken = tokenIssuer
                .issueRefreshToken(userId, familyId, UUID.randomUUID().toString())
                .value();

        assertRejected("not-a-jwt", WsCloseReason.TOKEN_INVALID);
        assertRejected(refreshToken, WsCloseReason.TOKEN_INVALID);
    }

    @Test
    @DisplayName("다른 기기에서 다시 로그인했으면 예전 로그인의 토큰은 TOKEN_EXPIRED")
    void rejectsTokenOfReplacedLogin() {
        String oldToken = loginAndIssue(Role.USER);
        login();

        assertRejected(oldToken, WsCloseReason.TOKEN_EXPIRED);
    }

    @Test
    @DisplayName("로그인 기록이 없으면(로그아웃, Refresh Token 만료) TOKEN_EXPIRED")
    void rejectsTokenWithoutLogin() {
        String token = loginAndIssue(Role.USER);
        redisTemplate.delete(RefreshTokenStore.key(userId));

        assertRejected(token, WsCloseReason.TOKEN_EXPIRED);
    }

    @Test
    @DisplayName("정지된 계정이면 기한이 있든 없든 ACCOUNT_SUSPENDED")
    void rejectsSuspendedAccount() {
        clock.fixAt(NOW);
        String token = loginAndIssue(Role.USER);

        redisTemplate
                .opsForValue()
                .set(
                        SecurityRedisKeys.suspended(userId),
                        NOW.plus(Duration.ofDays(1)).toString());
        assertRejected(token, WsCloseReason.ACCOUNT_SUSPENDED);

        redisTemplate.opsForValue().set(SecurityRedisKeys.suspended(userId), "permanent");
        assertRejected(token, WsCloseReason.ACCOUNT_SUSPENDED);
    }

    @Test
    @DisplayName("정지 기한이 지났으면 연결된다")
    void acceptsAfterSuspensionEnds() {
        clock.fixAt(NOW);
        String token = loginAndIssue(Role.USER);
        redisTemplate.opsForValue().set(SecurityRedisKeys.suspended(userId), NOW.toString());

        assertThat(verifier.verify(token).user().userId()).isEqualTo(userId);
    }

    @Test
    @DisplayName("강제 로그아웃(권한 회수·탈퇴) 전에 발급된 토큰은 TOKEN_INVALID")
    void rejectsTokenIssuedBeforeRevocation() {
        clock.fixAt(NOW);
        String token = loginAndIssue(Role.USER);
        redisTemplate
                .opsForValue()
                .set(SecurityRedisKeys.tokenRevokedBefore(userId), String.valueOf(NOW.getEpochSecond()));

        assertRejected(token, WsCloseReason.TOKEN_INVALID);
    }

    @Test
    @DisplayName("실제 정지 흐름(로그인 기록 삭제 후 정지 기록)이어도 TOKEN_EXPIRED가 아니라 ACCOUNT_SUSPENDED")
    void rejectsSuspendedAccountWhoseLoginWasRemoved() {
        clock.fixAt(NOW);
        String token = loginAndIssue(Role.USER);

        // specs/admin.md의 정지 처리 순서: 로그인 기록(Refresh Token)을 지우고 정지를 기록한다.
        redisTemplate.delete(RefreshTokenStore.key(userId));
        redisTemplate.opsForValue().set(SecurityRedisKeys.suspended(userId), "permanent");

        assertRejected(token, WsCloseReason.ACCOUNT_SUSPENDED);
    }

    @Test
    @DisplayName("실제 강제 로그아웃 흐름(로그인 기록 삭제 후 폐기 시각 기록)이어도 TOKEN_EXPIRED가 아니라 TOKEN_INVALID")
    void rejectsRevokedTokenWhoseLoginWasRemoved() {
        clock.fixAt(NOW);
        String token = loginAndIssue(Role.USER);

        redisTemplate.delete(RefreshTokenStore.key(userId));
        redisTemplate
                .opsForValue()
                .set(SecurityRedisKeys.tokenRevokedBefore(userId), String.valueOf(NOW.getEpochSecond()));

        assertRejected(token, WsCloseReason.TOKEN_INVALID);
    }

    // ---------------------------------------------------------------- 실제 STOMP 연결

    @Test
    @DisplayName("실제 서버에 지금 로그인의 토큰으로 CONNECT하면 연결되고, 다시 로그인한 뒤 예전 토큰으로는 TOKEN_EXPIRED로 거부된다")
    void connectsOverStomp() throws Exception {
        String oldToken = loginAndIssue(Role.USER);
        StompClient client = new StompClient();
        try {
            StompSession session = client.connect(oldToken, new Recorder()).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(session.isConnected()).isTrue();
            session.disconnect();

            login();
            Recorder recorder = new Recorder();
            client.connect(oldToken, recorder);
            assertThat(recorder.errorMessage.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .isEqualTo("TOKEN_EXPIRED");
        } finally {
            client.stop();
        }
    }

    // ---------------------------------------------------------------- 도우미

    /** 로그인처럼 Redis에 새 로그인 기록을 쓰고 familyId를 돌려준다. */
    private String login() {
        String familyId = UUID.randomUUID().toString();
        refreshTokenStore.replace(userId, familyId, UUID.randomUUID().toString());
        return familyId;
    }

    private String loginAndIssue(Role role) {
        return tokenIssuer.issueAccessToken(userId, role, login()).value();
    }

    private void assertRejected(String token, WsCloseReason reason) {
        assertThatThrownBy(() -> verifier.verify(token))
                .isInstanceOfSatisfying(
                        StompConnectRejectedException.class,
                        e -> assertThat(e.reason()).isEqualTo(reason));
    }

    private class StompClient {

        private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        private final WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());

        StompClient() {
            scheduler.initialize();
            client.setTaskScheduler(scheduler);
        }

        CompletableFuture<StompSession> connect(String accessToken, Recorder recorder) {
            WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
            handshakeHeaders.setOrigin(ALLOWED_ORIGIN);
            StompHeaders connectHeaders = new StompHeaders();
            connectHeaders.add("Authorization", "Bearer " + accessToken);
            return client.connectAsync("ws://localhost:" + port + "/ws", handshakeHeaders, connectHeaders, recorder);
        }

        void stop() {
            client.stop();
            scheduler.shutdown();
        }
    }

    /** 서버가 보낸 ERROR 프레임의 message 헤더를 기록한다. */
    private static class Recorder extends StompSessionHandlerAdapter {

        final CompletableFuture<String> errorMessage = new CompletableFuture<>();

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            errorMessage.complete(headers.getFirst("message"));
        }
    }
}
