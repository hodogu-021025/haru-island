package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.haruisland.chat.domain.ChatMessage;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.common.websocket.StompTokenVerifier;
import com.haruisland.common.websocket.StompTokenVerifier.VerifiedToken;
import com.haruisland.support.IntegrationTest;
import com.haruisland.world.WorldFacade;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * 실제 서버에 STOMP로 붙어서 전체 채팅을 끝까지 확인한다 (specs/chat.md).
 *
 * <p>서비스를 직접 부르는 {@link ChatSendTest}와 달리 주소({@code /app/island/{islandId}/chat},
 * {@code /topic/island/{islandId}/chat})가 맞는지, 보내는 모양이 명세와 같은지, 받는 쪽 검사(@Valid)가 실제로 걸리는지를 본다.
 * 주소나 칸 이름이 틀리면 여기서만 걸린다.
 *
 * <p>보내기는 "지금 그 섬에 들어가 있는지"를 보는데, 들어가려면 입장을 보내고 스냅샷을 기다려야 해서 여기서는
 * {@link WorldFacade}를 가짜로 두고 누가 들어가 있는지만 정해 준다 ({@link ChatSendTest}와 같다).
 *
 * <p>토큰 확인은 가짜 검증기로 바꿔 쓴다. 회원 번호는 이 클래스 전용 대역(83xx)이다.
 */
@IntegrationTest
class ChatStompTest {

    private static final String ALLOWED_ORIGIN = "http://localhost:5173";
    private static final long TIMEOUT_SECONDS = 5;

    /** 연결 중 만료에 걸리지 않도록 먼 미래로 둔다. */
    private static final Instant EXPIRES_AT = Instant.parse("2099-01-01T00:00:00Z");

    /** 구독이 자리 잡았는지 보려고 보내는 시험 메시지 (specs와 무관한 테스트 전용 값). */
    private static final String PROBE = "probe";

    /** 시험 메시지를 받은 뒤, 늦게 도착한 것까지 비우려고 기다리는 시간. */
    private static final long PROBE_DRAIN_MS = 200;

    private static final long ID_FROM = 8301;
    private static final long ID_TO = 8399;

    static final long OWNER = 8301;
    static final long WATCHER = 8302;
    static final long TALKER = 8303;
    static final long LONG_TALKER = 8304;
    static final long OUTSIDER = 8305;
    static final long CONTROL_TALKER = 8306;

    @LocalServerPort
    int port;

    @MockitoBean
    StompTokenVerifier verifier;

    @MockitoBean
    WorldFacade worldFacade;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    SimpMessageSendingOperations messaging;

    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private final WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
    private final List<StompSession> sessions = new ArrayList<>();

    Long islandId;
    String topic;

    ChatStompTest() {
        scheduler.initialize();
        client.setTaskScheduler(scheduler);
        // heartbeat를 끄면 테스트가 주기적으로 신호를 보내지 않아도 연결이 유지된다.
        client.setDefaultHeartbeat(new long[] {0, 0});
    }

    @BeforeEach
    void createIsland() {
        insertUser(OWNER, "스톰프섬장");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at)"
                        + " VALUES (?, '스톰프 섬', now(), now()) RETURNING id",
                Long.class,
                OWNER);
        insertMember(OWNER, "OWNER");
        for (long id : List.of(WATCHER, TALKER, LONG_TALKER, CONTROL_TALKER)) {
            insertUser(id, "스톰프섬원" + id);
            insertMember(id, "MEMBER");
            given(worldFacade.isIn(id, islandId)).willReturn(true);
        }
        // 외부인은 들어가 있지 않다. 정하지 않은 isIn은 Mockito가 false로 답한다.
        insertUser(OUTSIDER, "스톰프외부인");
        topic = "/topic/island/" + islandId + "/chat";
    }

    @AfterEach
    void cleanUp() {
        for (StompSession session : sessions) {
            if (session.isConnected()) {
                session.disconnect();
            }
        }
        client.stop();
        scheduler.shutdown();

        jdbcTemplate.update("DELETE FROM chat_messages WHERE sender_id BETWEEN ? AND ?", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM island_members WHERE user_id BETWEEN ? AND ?", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM islands WHERE owner_id BETWEEN ? AND ?", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM users WHERE id BETWEEN ? AND ?", ID_FROM, ID_TO);
    }

    @Test
    @DisplayName("섬원이 보내면 그 섬을 구독한 사람에게 명세 모양대로 도착한다")
    void deliversToIslandSubscribers() throws Exception {
        BlockingQueue<String> broadcast = watchTopic(connect(WATCHER));
        StompSession talking = connect(TALKER);

        sendChat(talking, "안녕하세요");

        String message = broadcast.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(message)
                .isNotNull()
                .contains("\"type\":\"MESSAGE\"")
                .contains("\"userId\":" + TALKER)
                .contains("\"nickname\":\"스톰프섬원" + TALKER + "\"")
                .contains("\"content\":\"안녕하세요\"");
    }

    @Test
    @DisplayName("200자가 넘으면 보낸 사람에게만 INVALID_INPUT 이 오고 아무도 받지 못한다")
    void rejectsTooLongContent() throws Exception {
        BlockingQueue<String> broadcast = watchTopic(connect(WATCHER));
        StompSession talking = connect(LONG_TALKER);
        BlockingQueue<String> errors = watchErrors(talking, LONG_TALKER);

        sendChat(talking, "가".repeat(ChatMessage.CONTENT_MAX_LENGTH + 1));

        assertThat(errors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                .isNotNull()
                .contains("\"code\":\"INVALID_INPUT\"")
                .contains("content");
        assertThat(broadcast.poll(1, TimeUnit.SECONDS)).isNull();
    }

    @Test
    @DisplayName("NUL 같은 제어 문자는 INVALID_INPUT 으로 막는다 (PostgreSQL이 저장하지 못해 500이 되는 것을 400으로)")
    void rejectsControlCharacters() throws Exception {
        BlockingQueue<String> broadcast = watchTopic(connect(WATCHER));
        StompSession talking = connect(CONTROL_TALKER);
        BlockingQueue<String> errors = watchErrors(talking, CONTROL_TALKER);

        // STOMP 프레임에는 NUL을 직접 쓸 수 없다 (프레임 끝 표시라서). JSON의 \u0000 으로 보내면 받는 쪽에서 진짜 NUL 한 글자가 된다.
        sendChat(talking, "null\\u0000byte");

        assertThat(errors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isNotNull().contains("\"code\":\"INVALID_INPUT\"");
        assertThat(broadcast.poll(1, TimeUnit.SECONDS)).isNull();
    }

    @Test
    @DisplayName("그 섬에 들어가 있지 않으면 보낸 사람에게 NOT_ISLAND_MEMBER 가 오고 연결은 끊기지 않는다")
    void rejectsSenderNotInIsland() throws Exception {
        BlockingQueue<String> broadcast = watchTopic(connect(WATCHER));
        StompSession outsider = connect(OUTSIDER);
        BlockingQueue<String> errors = watchErrors(outsider, OUTSIDER);

        sendChat(outsider, "끼어들기");

        assertThat(errors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                .isNotNull()
                .contains("\"code\":\"NOT_ISLAND_MEMBER\"");
        assertThat(broadcast.poll(1, TimeUnit.SECONDS)).isNull();
        assertThat(outsider.isConnected()).isTrue();
    }

    /** 그 회원으로 연결한다. 토큰 확인은 가짜 검증기가 통과시킨다. */
    private StompSession connect(long userId) throws Exception {
        String token = "token-" + userId;
        given(verifier.verify(token)).willReturn(new VerifiedToken(new AuthUser(userId, Role.USER), EXPIRES_AT));

        WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
        handshakeHeaders.setOrigin(ALLOWED_ORIGIN);
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("Authorization", "Bearer " + token);

        StompSession session = client.connectAsync(
                        "ws://localhost:" + port + "/ws",
                        handshakeHeaders,
                        connectHeaders,
                        new StompSessionHandlerAdapter() {})
                .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        sessions.add(session);
        return session;
    }

    /** 섬 채널을 구독하고 자리 잡을 때까지 기다린다. */
    private BlockingQueue<String> watchTopic(StompSession session) throws Exception {
        BlockingQueue<String> received = subscribe(session, topic);
        awaitSubscribed(received, topic, () -> messaging.convertAndSend(topic, PROBE));
        return received;
    }

    /** 내 에러 큐를 구독하고 자리 잡을 때까지 기다린다. */
    private BlockingQueue<String> watchErrors(StompSession session, long userId) throws Exception {
        BlockingQueue<String> received = subscribe(session, "/user/queue/errors");
        awaitSubscribed(
                received,
                "/user/queue/errors",
                () -> messaging.convertAndSendToUser(String.valueOf(userId), "/queue/errors", PROBE));
        return received;
    }

    /**
     * 구독이 자리 잡을 때까지 기다린다 ({@code IslandPresenceTest}와 같은 방식).
     *
     * <p>SUBSCRIBE 프레임은 서버에서 다른 프레임과 순서 없이 처리될 수 있어, 그냥 조금 기다렸다 보내면 가끔 구독보다 메시지가 먼저 처리된다.
     * 그래서 시험 메시지를 보내 돌아올 때까지 기다린다. 받은 뒤에는 늦게 도착한 시험 메시지가 남지 않게 잠깐 더 기다렸다 비운다.
     */
    private static void awaitSubscribed(BlockingQueue<String> received, String destination, Runnable probe)
            throws Exception {
        for (int i = 0; i < 50; i++) {
            probe.run();
            String body = received.poll(100, TimeUnit.MILLISECONDS);
            if (body != null && body.contains(PROBE)) {
                Thread.sleep(PROBE_DRAIN_MS);
                received.clear();
                return;
            }
        }
        throw new AssertionError("구독이 자리 잡지 않음: " + destination);
    }

    /** 그 주소를 구독하고, 받은 메시지 본문이 쌓이는 큐를 돌려준다. */
    private BlockingQueue<String> subscribe(StompSession session, String destination) {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        session.subscribe(destination, new StompSessionHandlerAdapter() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return byte[].class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add(new String((byte[]) payload, StandardCharsets.UTF_8));
            }
        });
        return received;
    }

    /** 프론트가 보내는 것과 같은 모양으로 보낸다. */
    private void sendChat(StompSession session, String content) {
        StompHeaders headers = new StompHeaders();
        headers.setDestination("/app/island/" + islandId + "/chat");
        headers.setContentType(MimeTypeUtils.APPLICATION_JSON);
        session.send(headers, ("{\"content\":\"" + content + "\"}").getBytes(StandardCharsets.UTF_8));
    }

    private void insertUser(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
    }

    private void insertMember(long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at)"
                        + " VALUES (?, ?, ?, now(), now())",
                islandId,
                userId,
                role);
    }
}
