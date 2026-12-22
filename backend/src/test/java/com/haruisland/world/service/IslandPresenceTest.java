package com.haruisland.world.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.haruisland.auth.AvatarChangedEvent;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.common.websocket.StompTokenVerifier;
import com.haruisland.common.websocket.StompTokenVerifier.VerifiedToken;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.island.IslandMemberRemovedEvent;
import com.haruisland.island.IslandMemberRemovedEvent.Reason;
import com.haruisland.support.IntegrationTest;
import com.haruisland.world.WorldFacade;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 실제 서버에 WebSocket으로 붙어서 섬 입장, 입장·퇴장 알림, 5초 퇴장 대기, 이동 중계를 확인한다 (specs/world.md, specs/island.md의 섬 입장).
 *
 * <p>STOMP 메시지 처리는 요청 스레드가 아니라서 회원과 섬을 실제로 커밋하고 테스트가 끝나면 지운다. 회원 번호는 DB가 정한 것을 쓴다.
 *
 * <p>섬: {@code home}(alice 섬장, bob 멤버), {@code other}(carol 섬장, alice 멤버). dave는 어느 섬에도 없다.
 *
 * <p>섬에서 빠짐({@link IslandMemberRemovedEvent})을 받는 {@link IslandRemovalListener}도 여기서 실제 연결로 본다.
 */
@IntegrationTest
class IslandPresenceTest {

    private static final Duration QUIET = Duration.ofMillis(500);

    @LocalServerPort
    int port;

    @MockitoBean
    StompTokenVerifier verifier;

    @Autowired
    WorldFacade worldFacade;

    @Autowired
    IslandEnterService enterService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    SimpMessageSendingOperations messaging;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    RateLimitProperties rateLimits;

    @Autowired
    SimpUserRegistry userRegistry;

    @Autowired
    SimpleBrokerMessageHandler simpleBroker;

    /** 이동 남은 횟수와 퇴장 대기가 쓰는 시계를 가진 스케줄러. 시간에 따라 결과가 달라지는 테스트에서 시계를 잠깐 고정한다. */
    @Autowired
    @Qualifier("messageBrokerTaskScheduler")
    ThreadPoolTaskScheduler brokerScheduler;

    private final List<RawStompClient> clients = new ArrayList<>();
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> islandIds = new ArrayList<>();

    long alice;
    long bob;
    long carol;
    long dave;
    long home;
    long other;

    @BeforeEach
    void setUp() {
        alice = insertUser();
        bob = insertUser();
        carol = insertUser();
        dave = insertUser();
        home = insertIsland(alice);
        other = insertIsland(carol);
        insertMember(home, bob, "MEMBER");
        insertMember(other, alice, "MEMBER");
    }

    @AfterEach
    void tearDown() throws Exception {
        for (RawStompClient client : clients) {
            client.closeQuietly();
        }
        for (Long islandId : islandIds) {
            jdbcTemplate.update("DELETE FROM island_members WHERE island_id = ?", islandId);
            jdbcTemplate.update("DELETE FROM islands WHERE id = ?", islandId);
        }
        for (Long userId : userIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @DisplayName("섬에 들어가면 그 섬에 JOIN이 가고, 들어간 사람은 접속자 위치가 담긴 스냅샷을 받는다")
    void enterPublishesJoinAndSnapshot() throws Exception {
        RawStompClient bobClient = connect(bob);
        watch(bobClient, presence(home));
        RawStompClient aliceClient = connect(alice);
        watchSnapshot(aliceClient, alice);

        aliceClient.sendJson(enter(home), "{}");

        String join = bobClient.nextMessage(presence(home));
        assertThat(JsonPath.<String>read(join, "$.type")).isEqualTo("JOIN");
        assertThat(JsonPath.<Number>read(join, "$.userId").longValue()).isEqualTo(alice);
        String snapshot = aliceClient.nextMessage(SNAPSHOT);
        assertThat(JsonPath.<Number>read(snapshot, "$.islandId").longValue()).isEqualTo(home);
        assertThat(JsonPath.<List<Number>>read(snapshot, "$.users[*].userId"))
                .extracting(Number::longValue)
                .containsExactly(alice);
        assertThat(JsonPath.<Object>read(snapshot, "$.users[0].x")).isNull();
        assertThat(JsonPath.<Object>read(snapshot, "$.theme")).isNull();
        assertThat(JsonPath.<String>read(snapshot, "$.serverTime")).isNotBlank();
    }

    @Test
    @DisplayName("브로커가 스냅샷 구독을 아직 등록하지 못했어도 입장 스냅샷은 그 구독으로 바로 간다")
    void snapshotReachesSubscriptionBeforeBrokerRegistersIt() throws Exception {
        RawStompClient aliceClient = connect(alice);
        watchSnapshot(aliceClient, alice);
        // 구독 프레임보다 입장이 먼저 처리된 상황을 만든다: 구독 기록에는 남아 있고, 브로커에는 아직 등록되지 않은 상태.
        String sessionId = userRegistry
                .getUser(String.valueOf(alice))
                .getSessions()
                .iterator()
                .next()
                .getId();
        simpleBroker.getSubscriptionRegistry().unregisterAllSubscriptions(sessionId);

        aliceClient.sendJson(enter(home), "{}");

        String snapshot = aliceClient.nextMessage(SNAPSHOT);
        assertThat(snapshot).isNotNull();
        assertThat(JsonPath.<Number>read(snapshot, "$.islandId").longValue()).isEqualTo(home);
    }

    @Test
    @DisplayName("움직이면 같은 섬 사람에게 userId를 붙여 중계하고, 나중에 들어온 사람은 스냅샷에서 마지막 위치를 받는다")
    void relaysMoveAndKeepsLastPose() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, move(home));

        aliceClient.sendJson(sendMove(home), pose(3, 12.5));

        String moved = bobClient.nextMessage(move(home));
        assertThat(JsonPath.<Number>read(moved, "$.userId").longValue()).isEqualTo(alice);
        assertThat(JsonPath.<Number>read(moved, "$.seq").longValue()).isEqualTo(3);
        assertThat(JsonPath.<Number>read(moved, "$.x").doubleValue()).isEqualTo(12.5);
        assertThat(JsonPath.<String>read(moved, "$.animState")).isEqualTo("WALK");

        String snapshot = enterAndWait(bobClient, bob, home);
        Map<String, Object> alicePose = JsonPath.<List<Map<String, Object>>>read(
                        snapshot, "$.users[?(@.userId == " + alice + ")]")
                .getFirst();
        assertThat(((Number) alicePose.get("x")).doubleValue()).isEqualTo(12.5);
    }

    @Test
    @DisplayName("지금 들어가 있지 않은 섬으로 보낸 이동은 버린다")
    void dropsMoveToAnotherIsland() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient carolClient = connect(carol);
        watch(carolClient, move(other));

        aliceClient.sendJson(sendMove(other), pose(1, 1.0));

        assertThat(carolClient.nextMessage(move(other), QUIET)).isNull();
        assertThat(aliceClient.isOpen()).isTrue();
    }

    @Test
    @DisplayName("한 사람의 이동이 한꺼번에 몰려오면 30번까지만 중계하고 나머지는 버리며, 조금 지나면 다시 중계한다")
    void throttlesMoveBurst() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, move(home));

        int sent = 90;
        for (int seq = 1; seq <= sent; seq++) {
            aliceClient.sendJson(sendMove(home), pose(seq, seq % 10));
        }
        int relayed = 0;
        while (bobClient.nextMessage(move(home), QUIET) != null) {
            relayed++;
        }

        // 처음 30번은 받고, 보내는 동안 다시 찬 만큼(초당 30번 꼴)만 더 받는다. 90번을 보내는 데 2초가 걸리지 않으므로 다 받지는 않는다.
        assertThat(relayed)
                .isGreaterThanOrEqualTo(IslandPresence.MOVE_PER_SECOND)
                .isLessThan(sent);
        assertThat(aliceClient.isOpen()).isTrue();

        Thread.sleep(200); // 6번 꼴로 다시 찬다
        aliceClient.sendJson(sendMove(home), pose(sent + 1, 9.9));
        String moved = bobClient.nextMessage(move(home));
        assertThat(JsonPath.<Number>read(moved, "$.seq").longValue()).isEqualTo(sent + 1);
    }

    @Test
    @DisplayName("다른 섬으로 옮겨 들어가도 이동 남은 횟수는 가득 차지 않는다 (섬을 번갈아 들어가 제한을 피하지 못함)")
    void switchingIslandsKeepsMoveBudget() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, move(home));
        RawStompClient carolClient = connect(carol);
        watch(carolClient, move(other));
        int perSecond = IslandPresence.MOVE_PER_SECOND;

        // 시계를 멈춰 남은 횟수가 시간으로 다시 차지 않게 한다. 그러면 CI가 느려도 결과가 같다.
        Clock realClock = brokerScheduler.getClock();
        brokerScheduler.setClock(Clock.fixed(realClock.instant(), realClock.getZone()));
        try {
            for (int seq = 1; seq <= perSecond; seq++) {
                aliceClient.sendJson(sendMove(home), pose(seq, seq % 10));
            }
            int relayedHome = 0;
            while (bobClient.nextMessage(move(home), QUIET) != null) {
                relayedHome++;
            }
            enterAndWait(aliceClient, alice, other);

            for (int seq = 1; seq <= perSecond; seq++) {
                aliceClient.sendJson(sendMove(other), pose(100 + seq, seq % 10));
            }
            int relayedOther = 0;
            while (carolClient.nextMessage(move(other), QUIET) != null) {
                relayedOther++;
            }

            // 앞 섬에서 1초 몫을 다 썼다. 옮기며 다시 가득 찼다면 다음 섬에서 30번이 모두 갔을 것이다.
            assertThat(relayedHome).isEqualTo(perSecond);
            assertThat(relayedOther).isZero();
        } finally {
            brokerScheduler.setClock(realClock);
        }
    }

    @Test
    @DisplayName("한 사람의 입장이 10초에 10번을 넘으면 연결을 끊지 않고 /user/queue/errors로 TOO_MANY_REQUESTS를 보내고 스냅샷은 보내지 않는다")
    void limitsEnterBurst() throws Exception {
        RawStompClient aliceClient = connect(alice);
        watchSnapshot(aliceClient, alice);
        watch(aliceClient, ERRORS, alice);
        int limit = rateLimits.islandEnter().limit();

        for (int i = 0; i <= limit; i++) {
            aliceClient.sendJson(enter(i % 2 == 0 ? home : other), "{}");
        }

        String error = aliceClient.nextMessage(ERRORS);
        assertThat(JsonPath.<String>read(error, "$.code")).isEqualTo("TOO_MANY_REQUESTS");
        int snapshots = 0;
        while (aliceClient.nextMessage(SNAPSHOT, QUIET) != null) {
            snapshots++;
        }
        assertThat(snapshots).isEqualTo(limit);
        assertThat(aliceClient.isOpen()).isTrue();
    }

    @Test
    @DisplayName("잘못된 이동 본문은 연결을 끊지 않고 /user/queue/errors로 INVALID_INPUT을 보낸다")
    void rejectsInvalidPose() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        watch(aliceClient, ERRORS, alice);

        aliceClient.sendJson(
                sendMove(home), "{\"seq\": 1, \"x\": 1e999, \"z\": 0, \"rotY\": 0, \"animState\": \"WALK\"}");

        String error = aliceClient.nextMessage(ERRORS);
        assertThat(JsonPath.<String>read(error, "$.code")).isEqualTo("INVALID_INPUT");
        assertThat(aliceClient.isOpen()).isTrue();
    }

    @Test
    @DisplayName("섬 범위 밖 좌표(가운데에서 20m 넘게)는 연결을 끊지 않고 INVALID_INPUT을 보내며 다른 사람에게 전하지 않는다")
    void rejectsOffIslandPose() throws Exception {
        RawStompClient aliceClient = connect(alice);
        RawStompClient bobClient = connect(bob);
        enterAndWait(aliceClient, alice, home);
        enterAndWait(bobClient, bob, home);
        watch(aliceClient, ERRORS, alice);
        watch(bobClient, move(home));

        aliceClient.sendJson(
                sendMove(home), "{\"seq\": 1, \"x\": 1e300, \"z\": 0, \"rotY\": 0, \"animState\": \"WALK\"}");

        String error = aliceClient.nextMessage(ERRORS);
        assertThat(JsonPath.<String>read(error, "$.code")).isEqualTo("INVALID_INPUT");
        assertThat(bobClient.nextMessage(move(home), QUIET)).isNull();
        assertThat(aliceClient.isOpen()).isTrue();
    }

    @Test
    @DisplayName("멤버가 아닌 섬에 들어가려 하면 연결을 끊지 않고 /user/queue/errors로 NOT_ISLAND_MEMBER를 보낸다")
    void rejectsEnteringOthersIsland() throws Exception {
        RawStompClient daveClient = connect(dave);
        watch(daveClient, ERRORS, dave);

        daveClient.sendJson(enter(home), "{}");

        String error = daveClient.nextMessage(ERRORS);
        assertThat(JsonPath.<String>read(error, "$.code")).isEqualTo("NOT_ISLAND_MEMBER");
        assertThat(daveClient.isOpen()).isTrue();
    }

    @Test
    @DisplayName("멤버가 아닌 섬 채널을 구독하면 ERROR NOT_ISLAND_MEMBER로 연결이 닫힌다")
    void rejectsSubscribingOthersIsland() throws Exception {
        RawStompClient daveClient = connect(dave);

        daveClient.subscribe(move(home));

        assertThat(daveClient.nextErrorMessage()).isEqualTo("NOT_ISLAND_MEMBER");
        daveClient.closeStatus();
    }

    @Test
    @DisplayName("다른 섬에 들어가면 앞 섬에 LEAVE, 새 섬에 JOIN이 간다")
    void switchingIslandsLeavesPreviousOne() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, presence(home));
        RawStompClient carolClient = connect(carol);
        watch(carolClient, presence(other));

        aliceClient.sendJson(enter(other), "{}");

        assertThat(JsonPath.<String>read(bobClient.nextMessage(presence(home)), "$.type"))
                .isEqualTo("LEAVE");
        assertThat(JsonPath.<String>read(carolClient.nextMessage(presence(other)), "$.type"))
                .isEqualTo("JOIN");
    }

    @Test
    @DisplayName("isIn은 지금 들어가 있는 섬에서만 true다 (입장 전, 다른 섬으로 옮긴 뒤, 서버가 끊은 뒤에는 false)")
    void isInFollowsCurrentIsland() throws Exception {
        RawStompClient aliceClient = connect(alice);
        assertThat(worldFacade.isIn(alice, home)).isFalse();

        enterAndWait(aliceClient, alice, home);
        assertThat(worldFacade.isIn(alice, home)).isTrue();
        assertThat(worldFacade.isIn(alice, other)).isFalse();

        // 스냅샷 큐는 이미 구독했으니 입장만 다시 보낸다.
        aliceClient.sendJson(enter(other), "{}");
        aliceClient.nextMessage(SNAPSHOT);
        assertThat(worldFacade.isIn(alice, home)).isFalse();
        assertThat(worldFacade.isIn(alice, other)).isTrue();

        worldFacade.disconnect(alice, WsCloseReason.LOGGED_OUT);
        assertThat(worldFacade.isIn(alice, other)).isFalse();
    }

    @Test
    @DisplayName("연결이 끊기면 5초 기다린 뒤 LEAVE가 간다. 기다리는 동안은 isIn이 true다")
    void leavesFiveSecondsAfterDisconnect() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, presence(home));

        aliceClient.closeQuietly();

        assertThat(bobClient.nextMessage(presence(home), Duration.ofSeconds(3))).isNull();
        assertThat(worldFacade.isIn(alice, home)).isTrue();
        String leave = bobClient.nextMessage(presence(home), Duration.ofSeconds(5));
        assertThat(JsonPath.<String>read(leave, "$.type")).isEqualTo("LEAVE");
        assertThat(JsonPath.<Number>read(leave, "$.userId").longValue()).isEqualTo(alice);
        assertThat(worldFacade.isIn(alice, home)).isFalse();
    }

    @Test
    @DisplayName("5초 안에 다시 붙어 같은 섬에 들어오면 LEAVE도 JOIN도 가지 않는다")
    void reconnectWithinWaitSendsNothing() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, presence(home));

        aliceClient.closeQuietly();
        aliceClient.closeStatus();
        RawStompClient again = connect(alice);
        enterAndWait(again, alice, home);

        assertThat(bobClient.nextMessage(presence(home), IslandPresence.LEAVE_DELAY.plusSeconds(1)))
                .isNull();
    }

    @Test
    @DisplayName("서버가 연결을 끊으면(WorldFacade.disconnect) 기다리지 않고 바로 LEAVE가 간다")
    void serverDisconnectLeavesImmediately() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, presence(home));

        worldFacade.disconnect(alice, WsCloseReason.LOGGED_OUT);

        String leave = bobClient.nextMessage(presence(home), Duration.ofSeconds(2));
        assertThat(JsonPath.<String>read(leave, "$.type")).isEqualTo("LEAVE");
        assertThat(aliceClient.closeStatus()).isEqualTo(WsCloseReason.LOGGED_OUT.toCloseStatus());
    }

    @Test
    @DisplayName("섬 화면을 떠났다고 알리면(/app/island/leave) 연결은 그대로 두고 바로 LEAVE가 가며, 다시 들어올 수 있다")
    void leaveMessageLeavesImmediatelyAndKeepsConnection() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, presence(home));

        aliceClient.sendJson("/app/island/leave", "{}");

        String leave = bobClient.nextMessage(presence(home), Duration.ofSeconds(2));
        assertThat(JsonPath.<String>read(leave, "$.type")).isEqualTo("LEAVE");
        assertThat(worldFacade.isIn(alice, home)).isFalse();
        assertThat(aliceClient.isOpen()).isTrue();

        // 섬 화면으로 돌아오면 같은 연결로 다시 들어간다.
        aliceClient.sendJson(enter(home), "{}");
        assertThat(JsonPath.<String>read(bobClient.nextMessage(presence(home)), "$.type"))
                .isEqualTo("JOIN");
        assertThat(worldFacade.isIn(alice, home)).isTrue();
    }

    @Test
    @DisplayName("회의를 열면 그 섬에 알림이 가고, 뒤에 들어온 사람은 스냅샷으로 받으며, 연 사람이 섬 화면을 떠나면 끝난다")
    void meetingReachesIslandAndLateEntrants() throws Exception {
        RawStompClient aliceClient = connect(alice);
        String before = enterAndWait(aliceClient, alice, home);
        assertThat(JsonPath.<Object>read(before, "$.meeting.meeting")).isNull();
        RawStompClient bobClient = connect(bob);
        watch(bobClient, meeting(home));

        aliceClient.sendJson(sendMeeting(home), "{\"action\": \"START\"}");

        String started = bobClient.nextMessage(meeting(home));
        assertThat(JsonPath.<Number>read(started, "$.meeting.hostId").longValue())
                .isEqualTo(alice);
        assertThat(JsonPath.<String>read(started, "$.meeting.phase")).isEqualTo("GATHERING");
        assertThat(JsonPath.<List<Number>>read(started, "$.meeting.attendees"))
                .extracting(Number::longValue)
                .containsExactly(alice);

        // 뒤에 들어온 사람은 스냅샷으로 같은 상태를 받는다 (번호도 마지막 알림과 같다).
        String snapshot = enterAndWait(bobClient, bob, home);
        assertThat(JsonPath.<Number>read(snapshot, "$.meeting.meeting.hostId").longValue())
                .isEqualTo(alice);
        assertThat(JsonPath.<Number>read(snapshot, "$.meeting.seq").longValue())
                .isEqualTo(JsonPath.<Number>read(started, "$.seq").longValue());

        bobClient.sendJson(sendMeeting(home), "{\"action\": \"JOIN\"}");
        String joined = bobClient.nextMessage(meeting(home));
        assertThat(JsonPath.<List<Number>>read(joined, "$.meeting.attendees"))
                .extracting(Number::longValue)
                .containsExactly(alice, bob);

        // 진행은 연 사람만 한다: 참석한 사람이 보낸 것은 버리고, 연 사람이 보낸 것만 알린다.
        bobClient.sendJson(sendMeeting(home), "{\"action\": \"PROCEED\"}");
        aliceClient.sendJson(sendMeeting(home), "{\"action\": \"PROCEED\"}");
        String running = bobClient.nextMessage(meeting(home));
        assertThat(JsonPath.<String>read(running, "$.meeting.phase")).isEqualTo("RUNNING");
        assertThat(JsonPath.<Number>read(running, "$.seq").longValue())
                .isEqualTo(JsonPath.<Number>read(joined, "$.seq").longValue() + 1);

        aliceClient.sendJson("/app/island/leave", "{}");
        String ended = bobClient.nextMessage(meeting(home), Duration.ofSeconds(2));
        assertThat(JsonPath.<Object>read(ended, "$.meeting")).isNull();
    }

    @Test
    @DisplayName("섬장이 아닌 섬원이 연 회의도 그 섬에 알려지고, 진행과 발언권 수락은 섬장이 아니라 연 사람이 한다")
    void memberOpensMeeting() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        watch(aliceClient, meeting(home));
        RawStompClient bobClient = connect(bob);
        enterAndWait(bobClient, bob, home);

        bobClient.sendJson(sendMeeting(home), "{\"action\": \"START\"}");

        String started = aliceClient.nextMessage(meeting(home));
        assertThat(JsonPath.<Number>read(started, "$.meeting.hostId").longValue())
                .isEqualTo(bob);
        assertThat(JsonPath.<List<Number>>read(started, "$.meeting.attendees"))
                .extracting(Number::longValue)
                .containsExactly(bob);

        // 섬장이라도 연 사람이 아니면 진행하지 못한다: 섬장이 보낸 것은 버리고, 연 사람이 보낸 것만 알린다.
        aliceClient.sendJson(sendMeeting(home), "{\"action\": \"PROCEED\"}");
        bobClient.sendJson(sendMeeting(home), "{\"action\": \"PROCEED\"}");
        String running = aliceClient.nextMessage(meeting(home));
        assertThat(JsonPath.<String>read(running, "$.meeting.phase")).isEqualTo("RUNNING");
        assertThat(JsonPath.<Number>read(running, "$.seq").longValue())
                .isEqualTo(JsonPath.<Number>read(started, "$.seq").longValue() + 1);

        // 섬장이 발언권을 요청하고, 연설하는 사람(연 사람)이 회원 번호로 수락한다.
        aliceClient.sendJson(sendMeeting(home), "{\"action\": \"REQUEST_FLOOR\"}");
        assertThat(aliceClient.nextMessage(meeting(home), QUIET))
                .as("참석하지 않으면 요청할 수 없다")
                .isNull();
        aliceClient.sendJson(sendMeeting(home), "{\"action\": \"JOIN\"}");
        aliceClient.nextMessage(meeting(home));
        aliceClient.sendJson(sendMeeting(home), "{\"action\": \"REQUEST_FLOOR\"}");
        String requested = aliceClient.nextMessage(meeting(home));
        assertThat(JsonPath.<Number>read(requested, "$.meeting.presenterId").longValue())
                .isEqualTo(bob);
        assertThat(JsonPath.<List<Number>>read(requested, "$.meeting.floorRequests"))
                .extracting(Number::longValue)
                .containsExactly(alice);
        bobClient.sendJson(sendMeeting(home), "{\"action\": \"ACCEPT_FLOOR\", \"userId\": " + alice + "}");
        String accepted = aliceClient.nextMessage(meeting(home));
        assertThat(JsonPath.<Number>read(accepted, "$.meeting.presenterId").longValue())
                .isEqualTo(alice);
        assertThat(JsonPath.<Number>read(accepted, "$.meeting.hostId").longValue())
                .isEqualTo(bob);

        bobClient.sendJson(sendMeeting(home), "{\"action\": \"END\"}");
        String ended = aliceClient.nextMessage(meeting(home));
        assertThat(JsonPath.<Object>read(ended, "$.meeting")).isNull();
    }

    @Test
    @DisplayName("알 수 없는 회의 요청은 연결을 끊지 않고 /user/queue/errors로 INVALID_INPUT을 보낸다")
    void rejectsUnknownMeetingAction() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        watch(aliceClient, ERRORS, alice);

        aliceClient.sendJson(sendMeeting(home), "{\"action\": \"DANCE\"}");

        assertThat(JsonPath.<String>read(aliceClient.nextMessage(ERRORS), "$.code"))
                .isEqualTo("INVALID_INPUT");
        assertThat(aliceClient.isOpen()).isTrue();
    }

    @Test
    @DisplayName("섬 화면을 떠났다 다시 들어와도 이동 남은 횟수는 가득 차지 않는다 (퇴장·입장을 번갈아 보내 제한을 피하지 못함)")
    void leavingAndReenteringKeepsMoveBudget() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, move(home));
        watch(bobClient, presence(home));
        int perSecond = IslandPresence.MOVE_PER_SECOND;

        // 시계를 멈춰 남은 횟수가 시간으로 다시 차지 않게 한다 (switchingIslandsKeepsMoveBudget과 같음).
        Clock realClock = brokerScheduler.getClock();
        brokerScheduler.setClock(Clock.fixed(realClock.instant(), realClock.getZone()));
        try {
            for (int seq = 1; seq <= perSecond; seq++) {
                aliceClient.sendJson(sendMove(home), pose(seq, seq % 10));
            }
            int relayedBefore = 0;
            while (bobClient.nextMessage(move(home), QUIET) != null) {
                relayedBefore++;
            }
            aliceClient.sendJson("/app/island/leave", "{}");
            assertThat(JsonPath.<String>read(bobClient.nextMessage(presence(home)), "$.type"))
                    .isEqualTo("LEAVE");
            aliceClient.sendJson(enter(home), "{}");
            assertThat(JsonPath.<String>read(bobClient.nextMessage(presence(home)), "$.type"))
                    .isEqualTo("JOIN");

            for (int seq = 1; seq <= perSecond; seq++) {
                aliceClient.sendJson(sendMove(home), pose(100 + seq, seq % 10));
            }

            assertThat(relayedBefore).isEqualTo(perSecond);
            assertThat(bobClient.nextMessage(move(home), QUIET)).isNull();
        } finally {
            brokerScheduler.setClock(realClock);
        }
    }

    @Test
    @DisplayName("섬 접근이 없어졌을 때 그 섬에 들어가 있으면 4006으로 닫고 바로 LEAVE가 간다")
    void revokeClosesWhenInThatIsland() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, other);
        RawStompClient carolClient = connect(carol);
        watch(carolClient, presence(other));

        assertThat(worldFacade.revokeIslandAccess(alice, other)).isTrue();

        String leave = carolClient.nextMessage(presence(other), Duration.ofSeconds(2));
        assertThat(JsonPath.<String>read(leave, "$.type")).isEqualTo("LEAVE");
        assertThat(aliceClient.closeStatus()).isEqualTo(WsCloseReason.ISLAND_ACCESS_REVOKED.toCloseStatus(other));
        assertThat(worldFacade.isIn(alice, other)).isFalse();
    }

    @Test
    @DisplayName("다른 섬에 들어가 있고 그 섬 채널도 구독하지 않으면 연결을 그대로 두고 false다 (알림은 부르는 쪽)")
    void revokeLeavesOtherIslandAlone() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, presence(home));

        assertThat(worldFacade.revokeIslandAccess(alice, other)).isFalse();

        assertThat(bobClient.nextMessage(presence(home), QUIET)).isNull();
        assertThat(aliceClient.isOpen()).isTrue();
        assertThat(worldFacade.isIn(alice, home)).isTrue();
    }

    @Test
    @DisplayName("다른 섬에 있어도 그 섬 채널을 구독 중이면 4006으로 닫는다 (닫지 않으면 그 섬 메시지를 계속 받음)")
    void revokeClosesWhenSubscribedToThatIsland() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        watch(aliceClient, move(other));
        RawStompClient bobClient = connect(bob);
        watch(bobClient, presence(home));

        assertThat(worldFacade.revokeIslandAccess(alice, other)).isTrue();

        assertThat(aliceClient.closeStatus()).isEqualTo(WsCloseReason.ISLAND_ACCESS_REVOKED.toCloseStatus(other));
        // 연결을 닫았으니 들어가 있던 섬에서도 기다리지 않고 바로 나간다.
        String leave = bobClient.nextMessage(presence(home), Duration.ofSeconds(2));
        assertThat(JsonPath.<String>read(leave, "$.type")).isEqualTo("LEAVE");
    }

    @Test
    @DisplayName("연결이 끊겨 퇴장 대기 중이어도 그 섬에 있었으면 5초를 기다리지 않고 바로 LEAVE가 간다")
    void revokeDuringLeaveWaitLeavesImmediately() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, other);
        RawStompClient carolClient = connect(carol);
        watch(carolClient, presence(other));
        aliceClient.closeQuietly();
        aliceClient.closeStatus();

        assertThat(worldFacade.revokeIslandAccess(alice, other)).isTrue();

        String leave = carolClient.nextMessage(presence(other), Duration.ofSeconds(2));
        assertThat(JsonPath.<String>read(leave, "$.type")).isEqualTo("LEAVE");
    }

    @Test
    @DisplayName("접속하지 않은 사람은 false이고, disconnect로는 ISLAND_ACCESS_REVOKED를 쓸 수 없다")
    void revokeWithoutConnectionAndOldReasonRejected() {
        assertThat(worldFacade.revokeIslandAccess(dave, home)).isFalse();
        assertThatThrownBy(() -> worldFacade.disconnect(alice, WsCloseReason.ISLAND_ACCESS_REVOKED))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("서버가 연결을 끊은 뒤 늦게 도착한 입장은 접속자에 넣지 않는다 (멤버 확인 직후 연결이 끊긴 경우)")
    void lateEnterAfterServerDisconnectIsIgnored() throws Exception {
        RawStompClient bobClient = connect(bob);
        enterAndWait(bobClient, bob, home);
        watch(bobClient, presence(home));
        RawStompClient aliceClient = connect(alice);
        String aliceSession = "이미 끊긴 연결";
        worldFacade.disconnect(alice, WsCloseReason.LOGGED_OUT);
        aliceClient.closeStatus();

        // 멤버 확인을 통과한 입장 처리가 끊기보다 늦게 섬에 넣으려는 상황과 같다.
        enterService.enter(alice, aliceSession, home);

        assertThat(bobClient.nextMessage(presence(home), QUIET)).isNull();
        String snapshot = enterAndWait(bobClient, bob, home);
        assertThat(JsonPath.<List<Number>>read(snapshot, "$.users[*].userId"))
                .extracting(Number::longValue)
                .containsExactly(bob);
    }

    @Test
    @DisplayName("스냅샷의 접속자와 JOIN에 아바타 캐릭터·펫이 담기고, LEAVE에는 담기지 않는다")
    void snapshotAndJoinCarryAvatar() throws Exception {
        setAvatar(alice, "character-robot", "animal-dog");
        RawStompClient bobClient = connect(bob);
        enterAndWait(bobClient, bob, home);
        watch(bobClient, presence(home));
        RawStompClient aliceClient = connect(alice);

        String snapshot = enterAndWait(aliceClient, alice, home);

        String join = bobClient.nextMessage(presence(home));
        assertThat(JsonPath.<String>read(join, "$.type")).isEqualTo("JOIN");
        assertThat(JsonPath.<String>read(join, "$.avatar.character")).isEqualTo("character-robot");
        assertThat(JsonPath.<String>read(join, "$.avatar.pet")).isEqualTo("animal-dog");
        Map<String, Object> aliceInSnapshot = JsonPath.<List<Map<String, Object>>>read(
                        snapshot, "$.users[?(@.userId == " + alice + ")]")
                .getFirst();
        assertThat(aliceInSnapshot.get("avatar"))
                .isEqualTo(Map.of("character", "character-robot", "pet", "animal-dog"));
        // 고른 적이 없는 bob은 기본 캐릭터, 펫 없음이다.
        Map<String, Object> bobInSnapshot = JsonPath.<List<Map<String, Object>>>read(
                        snapshot, "$.users[?(@.userId == " + bob + ")]")
                .getFirst();
        assertThat(JsonPath.<String>read(bobInSnapshot, "$.avatar.character")).isEqualTo("character-male-a");
        assertThat(JsonPath.<Object>read(bobInSnapshot, "$.avatar.pet")).isNull();

        worldFacade.disconnect(alice, WsCloseReason.LOGGED_OUT);
        String leave = bobClient.nextMessage(presence(home), Duration.ofSeconds(2));
        assertThat(JsonPath.<String>read(leave, "$.type")).isEqualTo("LEAVE");
        assertThat(JsonPath.<Map<String, Object>>read(leave, "$")).doesNotContainKey("avatar");
    }

    @Test
    @DisplayName("섬에 있는 사람이 캐릭터·펫을 바꾸면 커밋 뒤 그 섬에 LOOK이 가고, 나중에 들어온 사람은 바뀐 모습을 받는다")
    void changingAvatarPublishesLook() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, presence(home));

        changeAvatar(alice, "character-knight", "animal-fox");

        String look = bobClient.nextMessage(presence(home));
        assertThat(JsonPath.<String>read(look, "$.type")).isEqualTo("LOOK");
        assertThat(JsonPath.<Number>read(look, "$.userId").longValue()).isEqualTo(alice);
        assertThat(JsonPath.<String>read(look, "$.avatar.character")).isEqualTo("character-knight");
        assertThat(JsonPath.<String>read(look, "$.avatar.pet")).isEqualTo("animal-fox");

        String snapshot = enterAndWait(bobClient, bob, home);
        assertThat(JsonPath.<List<String>>read(snapshot, "$.users[?(@.userId == " + alice + ")].avatar.pet"))
                .containsExactly("animal-fox");
    }

    @Test
    @DisplayName("5초 안에 다시 붙어 같은 섬에 들어왔는데 그사이 생김새가 바뀌었으면 JOIN 없이 LOOK만 간다")
    void reconnectWithChangedAvatarSendsOnlyLook() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        RawStompClient bobClient = connect(bob);
        watch(bobClient, presence(home));

        aliceClient.closeQuietly();
        aliceClient.closeStatus();
        // 끊긴 사이 다른 곳에서 바뀌었다 (알림은 놓쳤다고 둔다).
        setAvatar(alice, "character-alien", "animal-penguin");
        RawStompClient again = connect(alice);
        enterAndWait(again, alice, home);

        String look = bobClient.nextMessage(presence(home));
        assertThat(JsonPath.<String>read(look, "$.type")).isEqualTo("LOOK");
        assertThat(JsonPath.<String>read(look, "$.avatar.pet")).isEqualTo("animal-penguin");
        assertThat(bobClient.nextMessage(presence(home), IslandPresence.LEAVE_DELAY.plusSeconds(1)))
                .isNull();
    }

    @Test
    @DisplayName("섬에 없는 사람이 바꾸거나, 바꾸는 트랜잭션이 롤백되면 LOOK을 보내지 않는다")
    void noLookWhenAbsentOrRolledBack() throws Exception {
        RawStompClient bobClient = connect(bob);
        enterAndWait(bobClient, bob, home);
        watch(bobClient, presence(home));

        // alice는 섬에 들어오지 않았다.
        changeAvatar(alice, "character-knight", null);
        // bob 자신의 변경이지만 롤백된다.
        transactionTemplate.executeWithoutResult(status -> {
            events.publishEvent(new AvatarChangedEvent(bob, "character-zombie", "animal-crab"));
            status.setRollbackOnly();
        });

        assertThat(bobClient.nextMessage(presence(home), QUIET)).isNull();
    }

    // ---- 섬에서 빠짐 (IslandMemberRemovedEvent) ----

    @Test
    @DisplayName("그 섬에 들어가 있다가 빠지면 커밋 뒤 4006으로 닫히고 그 섬에 LEAVE가 간다")
    void removedWhileInThatIslandCloses() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, other);
        RawStompClient carolClient = connect(carol);
        watch(carolClient, presence(other));

        removeMember(other, alice, Reason.KICKED);

        String leave = carolClient.nextMessage(presence(other), Duration.ofSeconds(2));
        assertThat(JsonPath.<String>read(leave, "$.type")).isEqualTo("LEAVE");
        assertThat(JsonPath.<Number>read(leave, "$.userId").longValue()).isEqualTo(alice);
        assertThat(aliceClient.closeStatus()).isEqualTo(WsCloseReason.ISLAND_ACCESS_REVOKED.toCloseStatus(other));
    }

    @Test
    @DisplayName("다른 섬에 있다가 빠지면 연결은 그대로 두고 ISLAND_REMOVED 알림만 간다")
    void removedWhileElsewhereNotifies() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, home);
        watch(aliceClient, NOTIFICATIONS, alice);

        removeMember(other, alice, Reason.KICKED);

        String notification = aliceClient.nextMessage(NOTIFICATIONS, Duration.ofSeconds(2));
        assertThat(JsonPath.<String>read(notification, "$.type")).isEqualTo("ISLAND_REMOVED");
        assertThat(JsonPath.<Number>read(notification, "$.islandId").longValue())
                .isEqualTo(other);
        assertThat(JsonPath.<String>read(notification, "$.reason")).isEqualTo("KICKED");
        assertThat(aliceClient.isOpen()).isTrue();
        assertThat(worldFacade.isIn(alice, home)).isTrue();
    }

    @Test
    @DisplayName("섬장이 탈퇴해 섬이 지워지면 남은 섬원마다 처리된다: 들어가 있던 사람은 4006, 접속만 한 사람은 알림")
    void islandDeletedHandlesEachMember() throws Exception {
        long erin = insertUser();
        insertMember(other, erin, "MEMBER");
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, other);
        RawStompClient erinClient = connect(erin);
        watch(erinClient, NOTIFICATIONS, erin);

        transactionTemplate.executeWithoutResult(status -> {
            events.publishEvent(new IslandMemberRemovedEvent(other, alice, Reason.ISLAND_DELETED));
            events.publishEvent(new IslandMemberRemovedEvent(other, erin, Reason.ISLAND_DELETED));
        });

        assertThat(aliceClient.closeStatus()).isEqualTo(WsCloseReason.ISLAND_ACCESS_REVOKED.toCloseStatus(other));
        String notification = erinClient.nextMessage(NOTIFICATIONS, Duration.ofSeconds(2));
        assertThat(JsonPath.<String>read(notification, "$.reason")).isEqualTo("ISLAND_DELETED");
        assertThat(erinClient.isOpen()).isTrue();
    }

    @Test
    @DisplayName("빠지는 트랜잭션이 롤백되면 닫지도 알리지도 않는다")
    void rolledBackRemovalDoesNothing() throws Exception {
        RawStompClient aliceClient = connect(alice);
        enterAndWait(aliceClient, alice, other);
        watch(aliceClient, NOTIFICATIONS, alice);
        RawStompClient carolClient = connect(carol);
        watch(carolClient, presence(other));

        transactionTemplate.executeWithoutResult(status -> {
            events.publishEvent(new IslandMemberRemovedEvent(other, alice, Reason.LEFT));
            status.setRollbackOnly();
        });

        assertThat(carolClient.nextMessage(presence(other), QUIET)).isNull();
        assertThat(aliceClient.nextMessage(NOTIFICATIONS, QUIET)).isNull();
        assertThat(aliceClient.isOpen()).isTrue();
        assertThat(worldFacade.isIn(alice, other)).isTrue();
    }

    // ---- 도우미 ----

    /** 나가기·내보내기와 같다: 소속 행을 지우고 같은 트랜잭션에서 이벤트를 낸 뒤 커밋한다. */
    private void removeMember(long islandId, long userId, Reason reason) {
        transactionTemplate.executeWithoutResult(status -> {
            jdbcTemplate.update("DELETE FROM island_members WHERE island_id = ? AND user_id = ?", islandId, userId);
            events.publishEvent(new IslandMemberRemovedEvent(islandId, userId, reason));
        });
    }

    /** 회원의 캐릭터·펫을 DB에 바로 넣는다 (입장할 때 읽는 값). */
    private void setAvatar(long userId, String character, String pet) {
        jdbcTemplate.update(
                "UPDATE users SET avatar_character = ?, avatar_pet = ? WHERE id = ?", character, pet, userId);
    }

    /** 내 정보에서 캐릭터·펫을 바꾼 것과 같다: 값을 바꾸고 같은 트랜잭션에서 이벤트를 낸 뒤 커밋한다. */
    private void changeAvatar(long userId, String character, String pet) {
        transactionTemplate.executeWithoutResult(status -> {
            setAvatar(userId, character, pet);
            events.publishEvent(new AvatarChangedEvent(userId, character, pet));
        });
    }

    private static final String SNAPSHOT = "/user/queue/island/snapshot";
    private static final String ERRORS = "/user/queue/errors";
    private static final String NOTIFICATIONS = "/user/queue/notifications";
    private static final String PROBE = "probe";

    private static String enter(long islandId) {
        return "/app/island/" + islandId + "/enter";
    }

    private static String presence(long islandId) {
        return "/topic/island/" + islandId + "/presence";
    }

    private static String move(long islandId) {
        return "/topic/island/" + islandId + "/move";
    }

    private static String sendMove(long islandId) {
        return "/app/island/" + islandId + "/move";
    }

    private static String meeting(long islandId) {
        return "/topic/island/" + islandId + "/meeting";
    }

    private static String sendMeeting(long islandId) {
        return "/app/island/" + islandId + "/meeting";
    }

    private static String pose(long seq, double x) {
        return "{\"seq\": " + seq + ", \"x\": " + x + ", \"z\": -4.1, \"rotY\": 1.57, \"animState\": \"WALK\"}";
    }

    /** 섬에 들어가고 스냅샷을 받을 때까지 기다린다. 스냅샷 본문을 돌려준다. */
    private String enterAndWait(RawStompClient client, long userId, long islandId) throws Exception {
        watchSnapshot(client, userId);
        client.sendJson(enter(islandId), "{}");
        return client.nextMessage(SNAPSHOT);
    }

    private void watchSnapshot(RawStompClient client, long userId) throws Exception {
        watch(client, SNAPSHOT, userId);
    }

    /** 섬 채널을 구독하고, 구독이 실제로 자리 잡을 때까지 기다린다. */
    private void watch(RawStompClient client, String topic) throws Exception {
        client.subscribe(topic);
        awaitSubscribed(client, topic, () -> messaging.convertAndSend(topic, PROBE));
    }

    /** 내 큐({@code /user/queue/...})를 구독하고, 구독이 실제로 자리 잡을 때까지 기다린다. */
    private void watch(RawStompClient client, String userQueue, long userId) throws Exception {
        client.subscribe(userQueue);
        String queue = userQueue.substring("/user".length());
        awaitSubscribed(client, userQueue, () -> messaging.convertAndSendToUser(String.valueOf(userId), queue, PROBE));
    }

    /**
     * 구독 프레임은 서버에서 다른 프레임과 순서 없이 처리될 수 있다. 그래서 시험 메시지를 보내 받을 때까지 기다린 뒤 비운다. 늦게 도착한 시험 메시지가
     * 남지 않게 시험 메시지를 받은 뒤 잠깐 더 기다린다.
     */
    private static void awaitSubscribed(RawStompClient client, String destination, Runnable probe) throws Exception {
        for (int i = 0; i < 50; i++) {
            probe.run();
            String received = client.nextMessage(destination, Duration.ofMillis(100));
            if (PROBE.equals(received)) {
                Thread.sleep(200);
                client.clear(destination);
                return;
            }
        }
        throw new AssertionError("구독이 자리 잡지 않음: " + destination);
    }

    private RawStompClient connect(long userId) throws Exception {
        String token = "presence-" + userId + "-" + clients.size();
        given(verifier.verify(token))
                .willReturn(new VerifiedToken(new AuthUser(userId, Role.USER), Instant.parse("2099-01-01T00:00:00Z")));
        RawStompClient client = RawStompClient.connect(port, token);
        clients.add(client);
        return client;
    }

    private long insertUser() {
        // 닉네임은 unique라서 다른 테스트와 겹치지 않게 만든다 (2~12자, 영문·숫자).
        String nickname = "pr" + (System.nanoTime() % 1_000_000_000L);
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                nickname);
        userIds.add(id);
        return id;
    }

    private long insertIsland(long ownerId) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '접속 섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                ownerId);
        islandIds.add(id);
        insertMember(id, ownerId, "OWNER");
        return id;
    }

    private void insertMember(long islandId, long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at)"
                        + " VALUES (?, ?, ?, now(), now())",
                islandId,
                userId,
                role);
    }
}
