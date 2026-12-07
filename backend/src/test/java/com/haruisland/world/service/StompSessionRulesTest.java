package com.haruisland.world.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.common.websocket.StompTokenVerifier;
import com.haruisland.common.websocket.StompTokenVerifier.VerifiedToken;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import com.haruisland.world.WorldFacade;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * 실제 서버에 WebSocket으로 붙어서 세션 규칙과 close 코드를 확인한다 (specs/world.md의 서버 세션 관리 규칙, 연결 종료 사유 코드).
 *
 * <p>STOMP 클라이언트는 close 코드를 알려 주지 않아서, WebSocket에 STOMP 프레임을 직접 써서 보낸다. 토큰 확인은 가짜 검증기로 바꿔
 * 사용자와 만료 시각을 정한다. 앱을 다른 테스트와 나눠 쓰므로 테스트마다 다른 userId를 쓴다.
 */
@IntegrationTest
class StompSessionRulesTest {

    private static final String ALLOWED_ORIGIN = "http://localhost:5173";
    private static final long TIMEOUT_SECONDS = 5;

    @LocalServerPort
    int port;

    @MockitoBean
    StompTokenVerifier verifier;

    @Autowired
    WorldFacade worldFacade;

    @Autowired
    StompSessionRegistry registry;

    @Autowired
    MutableClock clock;

    private final List<RawStompClient> clients = new ArrayList<>();

    @AfterEach
    void tearDown() throws Exception {
        clock.reset();
        for (RawStompClient client : clients) {
            client.closeQuietly();
        }
    }

    @Test
    @DisplayName("같은 사용자가 다시 연결하면 앞 연결이 4003 REPLACED로 닫힌다")
    void replacesPreviousConnection() throws Exception {
        RawStompClient first = connect(101L, inThirtyMinutes());
        RawStompClient second = connect(101L, inThirtyMinutes());

        assertThat(first.closeStatus()).isEqualTo(WsCloseReason.REPLACED.toCloseStatus());
        assertThat(second.isOpen()).isTrue();
    }

    @Test
    @DisplayName("밀려난 연결이 끊겨도 새 연결의 매핑은 그대로 남는다")
    void replacedDisconnectKeepsNewMapping() throws Exception {
        RawStompClient first = connect(102L, inThirtyMinutes());
        RawStompClient second = connect(102L, inThirtyMinutes());
        first.closeStatus();
        // 서버가 앞 연결의 끊김 처리를 마칠 시간을 준다. 늦게 끝나도 이 테스트가 틀리게 실패하지는 않는다.
        Thread.sleep(300);

        worldFacade.disconnect(102L, WsCloseReason.LOGGED_OUT);

        assertThat(second.closeStatus()).isEqualTo(WsCloseReason.LOGGED_OUT.toCloseStatus());
    }

    @Test
    @DisplayName("다른 사용자끼리는 서로 밀어내지 않는다")
    void differentUsersStayConnected() throws Exception {
        RawStompClient alice = connect(103L, inThirtyMinutes());
        RawStompClient bob = connect(104L, inThirtyMinutes());

        worldFacade.disconnect(103L, WsCloseReason.FORCE_DISCONNECTED);

        assertThat(alice.closeStatus()).isEqualTo(WsCloseReason.FORCE_DISCONNECTED.toCloseStatus());
        assertThat(bob.isOpen()).isTrue();
    }

    @Test
    @DisplayName("연결되지 않은 사용자를 끊으려 하면 아무 일도 없다")
    void disconnectWithoutConnectionDoesNothing() {
        worldFacade.disconnect(105L, WsCloseReason.ACCOUNT_SUSPENDED);
    }

    @Test
    @DisplayName("world 기능이 스스로 정하는 사유로는 끊을 수 없다")
    void rejectsInternalReasons() {
        assertThatThrownBy(() -> worldFacade.disconnect(106L, WsCloseReason.REPLACED))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> worldFacade.disconnect(106L, WsCloseReason.TOKEN_EXPIRED))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("토큰이 만료된 뒤 메시지를 보내면 4001 TOKEN_EXPIRED로 닫힌다")
    void closesOnMessageAfterExpiry() throws Exception {
        Instant expiresAt = inThirtyMinutes();
        RawStompClient client = connect(107L, expiresAt);

        clock.fixAt(expiresAt);
        client.send("SUBSCRIBE\nid:sub-0\ndestination:/topic/anything\n\n\u0000");

        assertThat(client.closeStatus()).isEqualTo(WsCloseReason.TOKEN_EXPIRED.toCloseStatus());
    }

    @Test
    @DisplayName("만료 전 메시지는 그대로 받는다")
    void keepsConnectionBeforeExpiry() throws Exception {
        Instant expiresAt = inThirtyMinutes();
        RawStompClient client = connect(108L, expiresAt);

        clock.fixAt(expiresAt.minusSeconds(1));
        client.send("SUBSCRIBE\nid:sub-0\ndestination:/topic/anything\n\n\u0000");
        registry.closeExpiredSessions();

        assertThat(client.isOpen()).isTrue();
    }

    @Test
    @DisplayName("가만히 있어도 주기 확인에서 만료되면 4001 TOKEN_EXPIRED로 닫힌다")
    void periodicCheckClosesExpiredConnection() throws Exception {
        Instant expiresAt = inThirtyMinutes();
        RawStompClient client = connect(109L, expiresAt);

        clock.fixAt(expiresAt);
        registry.closeExpiredSessions();

        assertThat(client.closeStatus()).isEqualTo(WsCloseReason.TOKEN_EXPIRED.toCloseStatus());
    }

    /** JWT 만료 시각처럼 초 단위로 자른다. */
    private Instant inThirtyMinutes() {
        return Instant.now().plus(Duration.ofMinutes(30)).truncatedTo(ChronoUnit.SECONDS);
    }

    /** 그 사용자로 연결하고 CONNECTED를 받을 때까지 기다린다. */
    private RawStompClient connect(long userId, Instant expiresAt) throws Exception {
        String token = "token-" + userId + "-" + clients.size();
        given(verifier.verify(token)).willReturn(new VerifiedToken(new AuthUser(userId, Role.USER), expiresAt));

        RawStompClient client = new RawStompClient();
        clients.add(client);
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin(ALLOWED_ORIGIN);
        new StandardWebSocketClient()
                .execute(client, headers, URI.create("ws://localhost:" + port + "/ws"))
                .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        client.send("CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\nAuthorization:Bearer " + token
                + "\n\n\u0000");
        client.connected.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        return client;
    }

    /** STOMP 프레임을 직접 주고받고, 서버가 닫은 close 코드를 기록한다. */
    private static class RawStompClient extends TextWebSocketHandler {

        final CompletableFuture<Void> connected = new CompletableFuture<>();
        final CompletableFuture<CloseStatus> closed = new CompletableFuture<>();
        private volatile WebSocketSession session;

        @Override
        public void afterConnectionEstablished(WebSocketSession session) {
            this.session = session;
        }

        @Override
        protected void handleTextMessage(WebSocketSession session, TextMessage message) {
            if (message.getPayload().startsWith("CONNECTED")) {
                connected.complete(null);
            }
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
            closed.complete(status);
        }

        void send(String frame) throws Exception {
            session.sendMessage(new TextMessage(frame));
        }

        CloseStatus closeStatus() throws Exception {
            return closed.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }

        boolean isOpen() {
            return !closed.isDone() && session.isOpen();
        }

        void closeQuietly() throws Exception {
            if (session != null && session.isOpen()) {
                session.close();
            }
        }
    }
}
