package com.haruisland.common.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.common.websocket.StompTokenVerifier.VerifiedToken;
import com.haruisland.support.IntegrationTest;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * 실제 서버에 STOMP로 붙어서 CONNECT 검사와 거부 사유 전달을 확인한다 (specs/world.md의 연결 인증).
 *
 * <p>토큰 확인은 가짜 검증기로 바꿔 쓴다. 여기서는 "검증기의 결과에 따라 연결을 받거나 거부하는가"만 본다. 실제 검증기(로그인 기능)는
 * auth.StompConnectAuthTest가 확인한다.
 */
@IntegrationTest
class StompConnectTest {

    private static final String ALLOWED_ORIGIN = "http://localhost:5173";
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-04T03:30:00Z");
    private static final long TIMEOUT_SECONDS = 5;

    @LocalServerPort
    int port;

    @MockitoBean
    StompTokenVerifier verifier;

    private final ThreadPoolTaskScheduler clientScheduler = new ThreadPoolTaskScheduler();
    private final WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());

    StompConnectTest() {
        clientScheduler.initialize();
        client.setTaskScheduler(clientScheduler);
        client.setDefaultHeartbeat(new long[] {WebSocketConfig.HEARTBEAT_MS, WebSocketConfig.HEARTBEAT_MS});
    }

    @AfterEach
    void tearDown() {
        client.stop();
        clientScheduler.shutdown();
    }

    @Test
    @DisplayName("올바른 토큰이면 연결되고 heartbeat 10초를 주고받는다")
    void connectsWithValidToken() throws Exception {
        given(verifier.verify("good-token")).willReturn(new VerifiedToken(new AuthUser(7L, Role.USER), EXPIRES_AT));
        Recorder recorder = new Recorder();

        StompSession session =
                connect(ALLOWED_ORIGIN, "Bearer good-token", recorder).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(session.isConnected()).isTrue();
        assertThat(recorder.connectedHeaders
                        .get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        .getHeartbeat())
                .containsExactly(WebSocketConfig.HEARTBEAT_MS, WebSocketConfig.HEARTBEAT_MS);
        session.disconnect();
    }

    @Test
    @DisplayName("Authorization 헤더가 없으면 TOKEN_INVALID로 거부한다")
    void rejectsMissingToken() throws Exception {
        assertThat(rejectedReason(null)).isEqualTo("TOKEN_INVALID");
    }

    @Test
    @DisplayName("Bearer 형식이 아니면 TOKEN_INVALID로 거부한다")
    void rejectsMalformedHeader() throws Exception {
        assertThat(rejectedReason("good-token")).isEqualTo("TOKEN_INVALID");
    }

    @Test
    @DisplayName("검증기가 만료라고 하면 TOKEN_EXPIRED로 거부한다")
    void rejectsExpiredToken() throws Exception {
        given(verifier.verify("expired-token"))
                .willThrow(new StompConnectRejectedException(WsCloseReason.TOKEN_EXPIRED));

        assertThat(rejectedReason("Bearer expired-token")).isEqualTo("TOKEN_EXPIRED");
    }

    @Test
    @DisplayName("검증기가 정지 계정이라고 하면 ACCOUNT_SUSPENDED로 거부한다")
    void rejectsSuspendedAccount() throws Exception {
        given(verifier.verify("suspended-token"))
                .willThrow(new StompConnectRejectedException(WsCloseReason.ACCOUNT_SUSPENDED));

        assertThat(rejectedReason("Bearer suspended-token")).isEqualTo("ACCOUNT_SUSPENDED");
    }

    @Test
    @DisplayName("허용되지 않은 Origin은 WebSocket 연결 자체가 막힌다")
    void rejectsUnknownOrigin() {
        CompletableFuture<StompSession> future = connect("http://evil.example", "Bearer good-token", new Recorder());

        assertThatThrownBy(() -> future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class);
    }

    /** CONNECT를 보내고 서버가 돌려준 ERROR 프레임의 message 헤더를 읽는다. */
    private String rejectedReason(String authorization) throws Exception {
        Recorder recorder = new Recorder();
        connect(ALLOWED_ORIGIN, authorization, recorder);
        return recorder.errorMessage.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private CompletableFuture<StompSession> connect(String origin, String authorization, Recorder recorder) {
        WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
        handshakeHeaders.setOrigin(origin);
        StompHeaders connectHeaders = new StompHeaders();
        if (authorization != null) {
            connectHeaders.add(StompAuthChannelInterceptor.AUTHORIZATION, authorization);
        }
        return client.connectAsync("ws://localhost:" + port + "/ws", handshakeHeaders, connectHeaders, recorder);
    }

    /** 서버가 보낸 CONNECTED 헤더와 ERROR 프레임을 기록한다. */
    private static class Recorder extends StompSessionHandlerAdapter {

        final CompletableFuture<StompHeaders> connectedHeaders = new CompletableFuture<>();
        final CompletableFuture<String> errorMessage = new CompletableFuture<>();

        @Override
        public void afterConnected(StompSession session, StompHeaders headers) {
            connectedHeaders.complete(headers);
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            errorMessage.complete(headers.getFirst("message"));
        }
    }
}
