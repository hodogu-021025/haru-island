package com.haruisland.common.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.common.websocket.StompTokenVerifier.VerifiedToken;
import com.haruisland.support.IntegrationTest;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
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
    private static final String CONNECT_GOOD =
            "CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer good-token\n\n\0";
    /** 연결 중 만료 확인(4001)에 걸리지 않도록 먼 미래로 둔다. */
    private static final Instant EXPIRES_AT = Instant.parse("2099-01-01T00:00:00Z");

    private static final long TIMEOUT_SECONDS = 5;
    /** 구독을 여럿 보낼 때 프레임 사이에 쉬는 시간. 구독 수만 셀 때는 등록을 오래 기다리지 않아도 된다. */
    private static final long SHORT_PAUSE_MS = 30;

    @LocalServerPort
    int port;

    @MockitoBean
    StompTokenVerifier verifier;

    @Autowired
    StompAuthChannelInterceptor interceptor;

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
    @DisplayName("Bearer의 대소문자는 가리지 않는다 (REST와 같음)")
    void acceptsLowercaseBearer() throws Exception {
        given(verifier.verify("good-token")).willReturn(new VerifiedToken(new AuthUser(7L, Role.USER), EXPIRES_AT));

        StompSession session =
                connect(ALLOWED_ORIGIN, "bearer good-token", new Recorder()).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(session.isConnected()).isTrue();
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

    @Test
    @DisplayName("CONNECT 대신 STOMP 프레임으로 붙어도 토큰을 확인한다")
    void rejectsStompFrameWithoutToken() throws Exception {
        String reply = firstReplyTo("STOMP\naccept-version:1.2\nhost:localhost\n\n\0");

        assertThat(reply).startsWith("ERROR").contains("message:TOKEN_INVALID");
    }

    @Test
    @DisplayName("STOMP 프레임도 올바른 토큰이면 연결된다")
    void connectsWithStompFrame() throws Exception {
        given(verifier.verify("good-token")).willReturn(new VerifiedToken(new AuthUser(7L, Role.USER), EXPIRES_AT));

        String reply = firstReplyTo("STOMP\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer good-token\n\n\0");

        assertThat(reply).startsWith("CONNECTED");
    }

    @Test
    @DisplayName("이미 인증한 연결에 다른 토큰으로 다시 CONNECT하면 받지 않는다")
    void rejectsSecondConnectOnSameConnection() throws Exception {
        given(verifier.verify("good-token")).willReturn(new VerifiedToken(new AuthUser(7L, Role.USER), EXPIRES_AT));
        given(verifier.verify("other-token")).willReturn(new VerifiedToken(new AuthUser(8L, Role.USER), EXPIRES_AT));

        List<String> replies = repliesTo(
                "CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer good-token\n\n\0",
                "CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer other-token\n\n\0");

        assertThat(replies.get(0)).startsWith("CONNECTED");
        // Spring이 막는다 ("Session already exists"라서 사유는 INTERNAL_ERROR). 받아 주게 바뀌면 연결의 주인만 다른 계정이 되고 연결
        // 목록은 처음 계정에 남아, 새 계정이 섬에서 내보내져도 이 연결을 끊지 못한다. 그때는 인터셉터에서 막아야 한다.
        assertThat(replies.get(1)).startsWith("ERROR");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "/topic/**",
                "/topic/*/1/presence",
                "/topic/isl*/1/move",
                "/topic/{a}/{b}/move",
                "/topic/island/1/mov?",
                "/queue/**",
                "/queue/island/snapshot-userabc",
                "/user/queue/**",
                // 빈 칸·끝의 /·공백·점·퍼센트가 든 주소: 섬 채널 확인이 주소를 기능과 다르게 읽을 여지가 있어 모양에서 막는다
                "/topic//island/1/move",
                "/topic/island/1/move/",
                "/topic/island/1/move ",
                "/topic/island/1/../2/move",
                "/topic/island/%31/move",
                "/topic",
                "/user/queue"
            })
    @DisplayName("패턴 주소, /queue 직접 구독, 모양이 이상한 주소는 ACCESS_DENIED로 끊긴다 (브로커가 Ant 패턴으로 해석해 남의 섬·개인 큐를 받게 됨)")
    void rejectsPatternAndRawQueueSubscriptions(String destination) throws Exception {
        given(verifier.verify("good-token")).willReturn(new VerifiedToken(new AuthUser(7L, Role.USER), EXPIRES_AT));

        List<String> replies = repliesTo(CONNECT_GOOD, "SUBSCRIBE\nid:sub-0\ndestination:" + destination + "\n\n\0");

        assertThat(replies.get(0)).startsWith("CONNECTED");
        assertThat(replies.get(1)).startsWith("ERROR").contains("message:ACCESS_DENIED");
    }

    @Test
    @DisplayName("개인 큐(/user/queue/...)와 /topic 주소는 그대로 구독된다")
    void acceptsUserQueueAndTopicSubscriptions() throws Exception {
        given(verifier.verify("good-token")).willReturn(new VerifiedToken(new AuthUser(7L, Role.USER), EXPIRES_AT));

        // 기본 브로커는 구독에 receipt를 주지 않는다. 그래서 두 주소를 구독한 뒤 없는 섬에 입장해 에러 큐로 오는 메시지를 받는다.
        // 구독 중 하나라도 거부됐다면 이 메시지 대신 ERROR가 먼저 온다.
        List<String> replies = repliesAfterSendingAll(
                2,
                CONNECT_GOOD,
                "SUBSCRIBE\nid:sub-0\ndestination:/topic/test/chat\n\n\0",
                "SUBSCRIBE\nid:sub-1\ndestination:/user/queue/errors\n\n\0",
                "SEND\ndestination:/app/island/0/enter\n\n\0");

        assertThat(replies.get(0)).startsWith("CONNECTED");
        assertThat(replies.get(1)).startsWith("MESSAGE").contains("NOT_ISLAND_MEMBER");
    }

    @Test
    @DisplayName("한 연결의 구독은 30개까지 받고, 31번째는 TOO_MANY_REQUESTS로 끊는다")
    void rejectsSubscriptionsOverLimit() throws Exception {
        given(verifier.verify("good-token")).willReturn(new VerifiedToken(new AuthUser(7L, Role.USER), EXPIRES_AT));
        int limit = StompAuthChannelInterceptor.MAX_SUBSCRIPTIONS_PER_CONNECTION;

        List<String> replies = repliesAfterSendingAll(
                2,
                SHORT_PAUSE_MS,
                Stream.concat(
                                Stream.of(CONNECT_GOOD),
                                IntStream.rangeClosed(0, limit).mapToObj(i -> topicSubscribe(i)))
                        .toArray(String[]::new));

        // 30개까지는 응답이 없고(기본 브로커는 구독에 응답하지 않음), 31번째에서 ERROR가 온다.
        assertThat(replies.get(0)).startsWith("CONNECTED");
        assertThat(replies.get(1)).startsWith("ERROR").contains("message:TOO_MANY_REQUESTS");
    }

    @Test
    @DisplayName("같은 id로 다시 구독하면 하나로 세고, 구독을 끊으면 그만큼 다시 구독할 수 있다")
    void countsDistinctSubscriptionsAndFreesOnUnsubscribe() throws Exception {
        given(verifier.verify("good-token")).willReturn(new VerifiedToken(new AuthUser(7L, Role.USER), EXPIRES_AT));
        int limit = StompAuthChannelInterceptor.MAX_SUBSCRIPTIONS_PER_CONNECTION;

        // 에러 큐 1 + 주소 (limit - 2)개 = limit - 1. 같은 id로 다시 구독해도 그대로, 하나 끊어 limit - 2, 둘 더해 limit.
        // 다시 구독·끊기를 세지 않았다면 마지막 구독이 limit을 넘어 ERROR가 온다.
        List<String> frames = new ArrayList<>();
        frames.add(CONNECT_GOOD);
        frames.add("SUBSCRIBE\nid:errors\ndestination:/user/queue/errors\n\n\0");
        IntStream.range(0, limit - 2).mapToObj(i -> topicSubscribe(i)).forEach(frames::add);
        frames.add(topicSubscribe(0));
        frames.add("UNSUBSCRIBE\nid:sub-1\n\n\0");
        frames.add(topicSubscribe(limit - 2));
        frames.add(topicSubscribe(limit - 1));
        frames.add("SEND\ndestination:/app/island/0/enter\n\n\0");

        List<String> replies = repliesAfterSendingAll(2, SHORT_PAUSE_MS, frames.toArray(String[]::new));

        assertThat(replies.get(0)).startsWith("CONNECTED");
        assertThat(replies.get(1)).startsWith("MESSAGE").contains("NOT_ISLAND_MEMBER");
    }

    @Test
    @DisplayName("연결이 끝나면(DISCONNECT) 그 연결의 구독 수를 잊는다")
    void forgetsSubscriptionsOfClosedConnection() {
        String sessionId = "subscription-count-test";

        interceptor.preSend(frame(StompCommand.SUBSCRIBE, sessionId, "sub-0", "/topic/test/forget"), null);
        assertThat(interceptor.tracks(sessionId)).isTrue();

        // 연결이 끊기면 Spring이 DISCONNECT를 만들어 같은 길로 넘긴다.
        interceptor.preSend(frame(StompCommand.DISCONNECT, sessionId, null, null), null);
        assertThat(interceptor.tracks(sessionId)).isFalse();
    }

    @Test
    @DisplayName("연결(CONNECT)하지 않고 구독하거나 보내면 거부한다")
    void rejectsFramesBeforeConnect() throws Exception {
        // 지금은 Spring이 먼저 막아서 사유가 INTERNAL_ERROR다. Spring이 막지 않게 바뀌어도 인터셉터가 TOKEN_INVALID로 막는다.
        assertThat(firstReplyTo("SUBSCRIBE\nid:sub-0\ndestination:/topic/island/1/chat\n\n\0"))
                .startsWith("ERROR");
        assertThat(firstReplyTo("SEND\ndestination:/app/island/1/enter\n\n\0")).startsWith("ERROR");
    }

    @Test
    @DisplayName("연결한 사람도 /topic으로 직접 보낼 수 없다: 구독자에게 전달되지 않고 ACCESS_DENIED로 끊긴다")
    void rejectsSendingStraightToTopic() throws Exception {
        given(verifier.verify("good-token")).willReturn(new VerifiedToken(new AuthUser(7L, Role.USER), EXPIRES_AT));
        given(verifier.verify("other-token")).willReturn(new VerifiedToken(new AuthUser(8L, Role.USER), EXPIRES_AT));
        // 섬 채널은 그 섬 멤버만 구독할 수 있어서(world의 IslandSubscriptionGuard), 구독 확인이 없는 주소로 시험한다.
        String destination = "/topic/test/chat";

        StompSession listening =
                connect(ALLOWED_ORIGIN, "Bearer good-token", new Recorder()).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        CompletableFuture<Object> received = new CompletableFuture<>();
        listening.subscribe(destination, new StompSessionHandlerAdapter() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return byte[].class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.complete(payload);
            }
        });

        Recorder sender = new Recorder();
        StompSession sending =
                connect(ALLOWED_ORIGIN, "Bearer other-token", sender).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        // 구독에는 응답이 없어서, 서버에 등록될 시간을 준 뒤 보낸다.
        Thread.sleep(300);
        sending.send(destination, "{\"userId\":7,\"content\":\"위조\"}".getBytes(StandardCharsets.UTF_8));

        assertThat(sender.errorMessage.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo("ACCESS_DENIED");
        assertThatThrownBy(() -> received.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
        listening.disconnect();
    }

    @Test
    @DisplayName("연결한 사람이 SEND 대신 MESSAGE 프레임을 /topic으로 보내도 구독자에게 전달되지 않고 ACCESS_DENIED로 끊긴다")
    void rejectsMessageFrameStraightToTopic() throws Exception {
        given(verifier.verify("good-token")).willReturn(new VerifiedToken(new AuthUser(7L, Role.USER), EXPIRES_AT));
        given(verifier.verify("other-token")).willReturn(new VerifiedToken(new AuthUser(8L, Role.USER), EXPIRES_AT));
        // 위 테스트와 같이 구독 확인이 없는 주소로 시험한다.
        String destination = "/topic/test/chat";

        StompSession listening =
                connect(ALLOWED_ORIGIN, "Bearer good-token", new Recorder()).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        CompletableFuture<Object> received = new CompletableFuture<>();
        listening.subscribe(destination, new StompSessionHandlerAdapter() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return byte[].class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.complete(payload);
            }
        });
        // 구독에는 응답이 없어서, 서버에 등록될 시간을 준다.
        Thread.sleep(300);

        // MESSAGE는 서버가 구독자에게 보내는 프레임이라 STOMP 클라이언트로는 보낼 수 없다. WebSocket에 프레임을 그대로 쓴다.
        // Spring은 SEND와 MESSAGE를 같은 종류로 다뤄서, 막지 않으면 브로커가 구독자에게 그대로 전달한다.
        List<String> replies = repliesTo(
                "CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer other-token\n\n\0",
                "MESSAGE\ndestination:" + destination
                        + "\nmessage-id:forged-1\nsubscription:sub-0\n\n{\"userId\":7,\"content\":\"위조\"}\0");

        assertThat(replies.get(0)).startsWith("CONNECTED");
        assertThatThrownBy(() -> received.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
        assertThat(replies.get(1)).startsWith("ERROR").contains("message:ACCESS_DENIED");
        listening.disconnect();
    }

    /** STOMP 클라이언트를 거치지 않고 프레임을 차례로 보낸다. 프레임 하나를 보낼 때마다 서버가 돌려준 프레임 하나를 기다려 모은다. */
    private List<String> repliesTo(String... frames) throws Exception {
        BlockingQueue<String> replies = new LinkedBlockingQueue<>();
        WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
        handshakeHeaders.setOrigin(ALLOWED_ORIGIN);
        WebSocketSession session = new StandardWebSocketClient()
                .execute(
                        new TextWebSocketHandler() {
                            @Override
                            protected void handleTextMessage(WebSocketSession session, TextMessage message) {
                                // heartbeat(줄바꿈 하나)는 프레임이 아니다.
                                if (!message.getPayload().isBlank()) {
                                    replies.add(message.getPayload());
                                }
                            }
                        },
                        handshakeHeaders,
                        URI.create("ws://localhost:" + port + "/ws"))
                .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        try {
            List<String> collected = new ArrayList<>();
            for (String frame : frames) {
                session.sendMessage(new TextMessage(frame));
                String reply = replies.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                collected.add(reply == null ? "(응답 없음)" : reply);
                if (reply != null && reply.startsWith("CONNECTED")) {
                    // Spring은 거부할 때 ERROR 프레임을 보내고 바로 연결을 닫는다. 그 순간 다른 스레드가 아직 CONNECTED를 보내는 중이면
                    // ERROR는 보내지지 않고 대기열에 들어가는데, 닫기는 대기열을 비우지 않아 ERROR가 사라진다 (Spring의
                    // ConcurrentWebSocketSessionDecorator). 이 테스트는 우리 거부 규칙을 보려는 것이라, CONNECTED 전송이 끝날 틈을 둔다.
                    // 실제로도 드물게 생길 수 있어 프론트는 사유 없이 닫히는 경우를 따로 처리한다 (specs/world.md).
                    Thread.sleep(200);
                }
            }
            return collected;
        } finally {
            session.close();
        }
    }

    /** {@link #repliesAfterSendingAll(int, long, String...)}을 프레임 사이 300ms로. */
    private List<String> repliesAfterSendingAll(int count, String... frames) throws Exception {
        return repliesAfterSendingAll(count, 300, frames);
    }

    /**
     * 프레임을 기다리지 않고 모두 보낸 뒤 서버가 돌려준 프레임을 {@code count}개 모은다. 응답이 없는 프레임(구독)이 섞였을 때 쓴다.
     *
     * <p>서버는 받은 프레임을 스레드 풀에서 처리해서 순서가 보장되지 않는다. 구독이 등록될 시간을 주려고 프레임 사이에 {@code pauseMillis}만큼
     * 쉰다. CONNECTED 뒤에는 늘 300ms를 쉰다 ({@link #repliesTo}의 ERROR 유실 설명).
     */
    private List<String> repliesAfterSendingAll(int count, long pauseMillis, String... frames) throws Exception {
        BlockingQueue<String> replies = new LinkedBlockingQueue<>();
        WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
        handshakeHeaders.setOrigin(ALLOWED_ORIGIN);
        WebSocketSession session = new StandardWebSocketClient()
                .execute(
                        new TextWebSocketHandler() {
                            @Override
                            protected void handleTextMessage(WebSocketSession session, TextMessage message) {
                                if (!message.getPayload().isBlank()) {
                                    replies.add(message.getPayload());
                                }
                            }
                        },
                        handshakeHeaders,
                        URI.create("ws://localhost:" + port + "/ws"))
                .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        try {
            for (String frame : frames) {
                session.sendMessage(new TextMessage(frame));
                Thread.sleep(frame.startsWith("CONNECT") ? 300 : pauseMillis);
            }
            List<String> collected = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                String reply = replies.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                collected.add(reply == null ? "(응답 없음)" : reply);
            }
            return collected;
        } finally {
            session.close();
        }
    }

    /** id {@code sub-{i}}로 {@code /topic/test/s{i}}를 구독하는 프레임. */
    private static String topicSubscribe(int i) {
        return "SUBSCRIBE\nid:sub-" + i + "\ndestination:/topic/test/s" + i + "\n\n\0";
    }

    /** 인터셉터에 바로 넘길, 로그인한 연결의 프레임. */
    private static Message<byte[]> frame(
            StompCommand command, String sessionId, String subscriptionId, String destination) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setSessionId(sessionId);
        accessor.setUser(new StompPrincipal(new AuthUser(7L, Role.USER), EXPIRES_AT));
        if (subscriptionId != null) {
            accessor.setSubscriptionId(subscriptionId);
        }
        if (destination != null) {
            accessor.setDestination(destination);
        }
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    /** STOMP 클라이언트를 거치지 않고 프레임을 그대로 보낸 뒤, 서버가 처음 돌려준 프레임을 읽는다. */
    private String firstReplyTo(String frame) throws Exception {
        CompletableFuture<String> reply = new CompletableFuture<>();
        WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
        handshakeHeaders.setOrigin(ALLOWED_ORIGIN);
        WebSocketSession session = new StandardWebSocketClient()
                .execute(
                        new TextWebSocketHandler() {
                            @Override
                            protected void handleTextMessage(WebSocketSession session, TextMessage message) {
                                reply.complete(message.getPayload());
                            }
                        },
                        handshakeHeaders,
                        URI.create("ws://localhost:" + port + "/ws"))
                .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        try {
            session.sendMessage(new TextMessage(frame));
            return reply.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            session.close();
        }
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
