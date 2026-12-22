package com.haruisland.world.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.world.IslandLeftEvent;
import com.haruisland.world.domain.MeetingAction;
import com.haruisland.world.domain.MeetingPhase;
import com.haruisland.world.dto.MeetingEvent;
import com.haruisland.world.dto.MeetingState;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.simp.SimpMessageSendingOperations;

/**
 * 섬 회의의 규칙 ({@link IslandMeetings}, specs/world.md "회의 알림과 참석"). 메모리의 상태만 보므로 서버를 띄우지 않고, 섬에 있는지와
 * 호출 횟수가 남았는지는 정해 놓고 본다.
 *
 * <p>섬 {@code HOME}에 OWNER·MEMBER·OTHER 셋이 들어와 있다. 회의 규칙은 섬장인지를 보지 않아서(누구나 열고, 연 사람이 진행한다)
 * 이름은 누가 열었는지 읽기 쉽게 붙인 것일 뿐이다.
 */
class IslandMeetingsTest {

    private static final Long HOME = 10L;
    private static final Long OWNER = 1L;
    private static final Long MEMBER = 2L;
    private static final Long OTHER = 3L;
    private static final String TOPIC = "/topic/island/10/meeting";

    private final SimpMessageSendingOperations messaging = mock(SimpMessageSendingOperations.class);
    private final IslandPresence presence = mock(IslandPresence.class);
    private final RateLimiter rateLimiter = mock(RateLimiter.class);
    private final IslandMeetings meetings =
            new IslandMeetings(messaging, presence, rateLimiter, mock(RateLimitProperties.class));

    @BeforeEach
    void setUp() {
        for (Long userId : List.of(OWNER, MEMBER, OTHER)) {
            given(presence.isIn(userId, HOME)).willReturn(true);
        }
        given(rateLimiter.tryAcquire(any(), any(), any())).willReturn(true);
    }

    @Test
    @DisplayName("회의를 열면 연 사람만 참석한 모으는 중 상태를 그 섬에 알린다")
    void startOpensGathering() {
        send(OWNER, MeetingAction.START);

        assertThat(lastSent().meeting()).isEqualTo(gathering(OWNER));
        assertThat(meetings.current(HOME).meeting()).isEqualTo(lastSent().meeting());
    }

    @Test
    @DisplayName("누가 열든 그 사람이 연 사람이 되고, 다른 사람은 진행하거나 끝내지 못한다")
    void memberStarts() {
        send(MEMBER, MeetingAction.START);

        assertThat(lastSent().meeting()).isEqualTo(gathering(MEMBER));

        clearInvocations(messaging);
        send(OWNER, MeetingAction.PROCEED);
        send(OWNER, MeetingAction.END);

        assertThat(meetings.current(HOME).meeting()).isEqualTo(gathering(MEMBER));
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("그 섬에 들어와 있지 않으면 열지 못하고 아무것도 알리지 않는다")
    void onlyPresentStarts() {
        given(presence.isIn(OWNER, HOME)).willReturn(false);
        send(OWNER, MeetingAction.START);

        assertThat(meetings.current(HOME).meeting()).isNull();
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("이미 열려 있으면 누가 다시 열어도 바뀌지 않고 알리지 않는다")
    void startIsIdempotent() {
        send(OWNER, MeetingAction.START);
        send(MEMBER, MeetingAction.JOIN);
        clearInvocations(messaging);

        send(OWNER, MeetingAction.START);
        send(OTHER, MeetingAction.START);

        assertThat(meetings.current(HOME).meeting().hostId()).isEqualTo(OWNER);
        assertThat(meetings.current(HOME).meeting().attendees()).containsExactly(OWNER, MEMBER);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("참석하면 참석한 순서대로 들어가고, 두 번 참석해도 한 번만 알린다")
    void joinAddsOnce() {
        send(OWNER, MeetingAction.START);
        send(OTHER, MeetingAction.JOIN);
        send(MEMBER, MeetingAction.JOIN);
        clearInvocations(messaging);

        send(MEMBER, MeetingAction.JOIN);

        assertThat(meetings.current(HOME).meeting().attendees()).containsExactly(OWNER, OTHER, MEMBER);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("회의가 없으면 참석·나가기·진행·끝내기는 아무 일도 하지 않는다")
    void nothingWithoutMeeting() {
        for (MeetingAction action :
                List.of(MeetingAction.JOIN, MeetingAction.LEAVE, MeetingAction.PROCEED, MeetingAction.END)) {
            send(OWNER, action);
        }

        assertThat(meetings.current(HOME).meeting()).isNull();
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("참석한 사람이 나가면 참석에서 빠지고, 참석하지 않은 사람이 나가면 알리지 않는다")
    void attendeeLeaves() {
        send(OWNER, MeetingAction.START);
        send(MEMBER, MeetingAction.JOIN);

        send(MEMBER, MeetingAction.LEAVE);
        assertThat(lastSent().meeting().attendees()).containsExactly(OWNER);

        clearInvocations(messaging);
        send(OTHER, MeetingAction.LEAVE);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("진행과 끝내기는 연 사람만 한다")
    void onlyHostProceedsAndEnds() {
        send(OWNER, MeetingAction.START);
        send(MEMBER, MeetingAction.JOIN);

        send(MEMBER, MeetingAction.PROCEED);
        send(MEMBER, MeetingAction.END);
        assertThat(meetings.current(HOME).meeting().phase()).isEqualTo(MeetingPhase.GATHERING);

        send(OWNER, MeetingAction.PROCEED);
        assertThat(lastSent().meeting().phase()).isEqualTo(MeetingPhase.RUNNING);

        send(OWNER, MeetingAction.END);
        assertThat(lastSent().meeting()).isNull();
        assertThat(meetings.current(HOME).meeting()).isNull();
    }

    @Test
    @DisplayName("연 사람이 나가기를 보내도 회의가 끝난다")
    void hostLeavingEnds() {
        send(OWNER, MeetingAction.START);
        send(MEMBER, MeetingAction.JOIN);

        send(OWNER, MeetingAction.LEAVE);

        assertThat(lastSent().meeting()).isNull();
    }

    @Test
    @DisplayName("연 사람이 섬에서 퇴장하면 회의가 끝나고, 참석한 사람이 퇴장하면 참석에서 빠진다")
    void leavingIslandUpdatesMeeting() {
        send(OWNER, MeetingAction.START);
        send(MEMBER, MeetingAction.JOIN);

        meetings.onIslandLeft(new IslandLeftEvent(MEMBER, HOME));
        assertThat(lastSent().meeting().attendees()).containsExactly(OWNER);

        meetings.onIslandLeft(new IslandLeftEvent(OWNER, HOME));
        assertThat(lastSent().meeting()).isNull();
    }

    @Test
    @DisplayName("다른 섬에서 퇴장한 것은 이 섬의 회의를 바꾸지 않는다")
    void leavingOtherIslandIsIgnored() {
        send(OWNER, MeetingAction.START);
        clearInvocations(messaging);

        meetings.onIslandLeft(new IslandLeftEvent(OWNER, 99L));

        assertThat(meetings.current(HOME).meeting()).isNotNull();
        verify(messaging, never()).convertAndSend(any(String.class), any(Object.class));
    }

    @Test
    @DisplayName("확인과 넣기 사이에 섬에서 퇴장했으면 넣은 참석을 다시 뺀다")
    void removesAttendeeWhoLeftMeanwhile() {
        send(OWNER, MeetingAction.START);
        // 처음 확인에는 섬에 있고, 넣은 뒤 다시 보면 없다.
        given(presence.isIn(MEMBER, HOME)).willReturn(true, false);

        send(MEMBER, MeetingAction.JOIN);

        assertThat(meetings.current(HOME).meeting().attendees()).containsExactly(OWNER);
    }

    @Test
    @DisplayName("번호는 상태가 바뀔 때마다 커지고, 스냅샷의 번호는 마지막으로 알린 번호와 같다")
    void seqGrowsWithEachChange() {
        long before = meetings.current(HOME).seq();

        send(OWNER, MeetingAction.START);
        long started = lastSent().seq();
        send(MEMBER, MeetingAction.JOIN);

        assertThat(started).isGreaterThan(before);
        assertThat(lastSent().seq()).isGreaterThan(started);
        assertThat(meetings.current(HOME).seq()).isEqualTo(lastSent().seq());
    }

    @Test
    @DisplayName("연 사람이 확인과 넣기 사이에 섬에서 퇴장했으면 연 회의를 다시 끝낸다")
    void endsMeetingWhoseHostLeftMeanwhile() {
        // 처음 확인에는 섬에 있고, 연 뒤 다시 보면 없다.
        given(presence.isIn(OWNER, HOME)).willReturn(true, false);

        send(OWNER, MeetingAction.START);

        assertThat(meetings.current(HOME).meeting()).isNull();
        assertThat(lastSent().meeting()).isNull();
    }

    @Test
    @DisplayName("참석자가 발언권을 요청하고 연설하는 사람이 수락하면 연설하는 사람이 바뀌고, 다른 요청은 남는다")
    void acceptingPassesFloor() {
        startRunning(MEMBER, OTHER);

        send(MEMBER, MeetingAction.REQUEST_FLOOR);
        send(OTHER, MeetingAction.REQUEST_FLOOR);
        assertThat(lastSent().meeting().presenterId()).isEqualTo(OWNER);
        assertThat(lastSent().meeting().floorRequests()).containsExactly(MEMBER, OTHER);

        send(OWNER, MeetingAction.ACCEPT_FLOOR, MEMBER);
        assertThat(lastSent().meeting().hostId()).isEqualTo(OWNER);
        assertThat(lastSent().meeting().presenterId()).isEqualTo(MEMBER);
        assertThat(lastSent().meeting().floorRequests()).containsExactly(OTHER);

        // 이제 수락하는 사람은 새로 연설하는 사람이다.
        send(OWNER, MeetingAction.ACCEPT_FLOOR, OTHER);
        assertThat(meetings.current(HOME).meeting().presenterId()).isEqualTo(MEMBER);
        send(MEMBER, MeetingAction.ACCEPT_FLOOR, OTHER);
        assertThat(lastSent().meeting().presenterId()).isEqualTo(OTHER);
        assertThat(lastSent().meeting().floorRequests()).isEmpty();
    }

    @Test
    @DisplayName("거절하거나 스스로 취소하면 요청만 사라지고 연설하는 사람은 그대로다")
    void decliningAndCancelling() {
        startRunning(MEMBER, OTHER);
        send(MEMBER, MeetingAction.REQUEST_FLOOR);
        send(OTHER, MeetingAction.REQUEST_FLOOR);

        send(OTHER, MeetingAction.DECLINE_FLOOR, MEMBER);
        assertThat(meetings.current(HOME).meeting().floorRequests()).containsExactly(MEMBER, OTHER);

        send(OWNER, MeetingAction.DECLINE_FLOOR, MEMBER);
        assertThat(lastSent().meeting().floorRequests()).containsExactly(OTHER);
        send(OTHER, MeetingAction.CANCEL_FLOOR);
        assertThat(lastSent().meeting().floorRequests()).isEmpty();
        assertThat(lastSent().meeting().presenterId()).isEqualTo(OWNER);
    }

    @Test
    @DisplayName("모으는 중이거나, 참석하지 않았거나, 연 사람이거나, 이미 연설 중이거나, 이미 요청했으면 요청을 받지 않는다")
    void ignoresInvalidFloorRequests() {
        send(OWNER, MeetingAction.START);
        send(MEMBER, MeetingAction.JOIN);
        clearInvocations(messaging);
        send(MEMBER, MeetingAction.REQUEST_FLOOR);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));

        send(OWNER, MeetingAction.PROCEED);
        send(MEMBER, MeetingAction.REQUEST_FLOOR);
        clearInvocations(messaging);
        send(MEMBER, MeetingAction.REQUEST_FLOOR);
        send(OTHER, MeetingAction.REQUEST_FLOOR);
        send(OWNER, MeetingAction.REQUEST_FLOOR);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));

        send(OWNER, MeetingAction.ACCEPT_FLOOR, MEMBER);
        clearInvocations(messaging);
        send(MEMBER, MeetingAction.REQUEST_FLOOR);
        send(OWNER, MeetingAction.REQUEST_FLOOR);
        assertThat(meetings.current(HOME).meeting().floorRequests()).isEmpty();
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("요청하지 않은 사람이나 대상 없이는 넘기지 못한다")
    void acceptsOnlyRequesters() {
        startRunning(MEMBER);
        clearInvocations(messaging);

        send(OWNER, MeetingAction.ACCEPT_FLOOR, MEMBER);
        send(OWNER, MeetingAction.ACCEPT_FLOOR, null);
        send(OWNER, MeetingAction.DECLINE_FLOOR, null);

        assertThat(meetings.current(HOME).meeting().presenterId()).isEqualTo(OWNER);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("연설을 마치거나 연 사람이 가져오면 발언권이 연 사람에게 돌아가고, 다른 참석자는 돌리지 못한다")
    void returningFloor() {
        startRunning(MEMBER, OTHER);
        giveFloorTo(MEMBER);

        send(OTHER, MeetingAction.RETURN_FLOOR);
        assertThat(meetings.current(HOME).meeting().presenterId()).isEqualTo(MEMBER);
        send(MEMBER, MeetingAction.RETURN_FLOOR);
        assertThat(lastSent().meeting().presenterId()).isEqualTo(OWNER);

        giveFloorTo(MEMBER);
        send(OWNER, MeetingAction.RETURN_FLOOR);
        assertThat(lastSent().meeting().presenterId()).isEqualTo(OWNER);

        clearInvocations(messaging);
        send(OWNER, MeetingAction.RETURN_FLOOR);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("연설하던 사람이 나가거나 섬에서 퇴장하면 발언권이 연 사람에게 돌아가고, 기다리던 사람이 나가면 요청도 사라진다")
    void leavingGivesFloorBack() {
        startRunning(MEMBER, OTHER);
        send(OTHER, MeetingAction.REQUEST_FLOOR);
        giveFloorTo(MEMBER);

        send(MEMBER, MeetingAction.LEAVE);
        assertThat(lastSent().meeting().presenterId()).isEqualTo(OWNER);
        assertThat(lastSent().meeting().floorRequests()).containsExactly(OTHER);

        meetings.onIslandLeft(new IslandLeftEvent(OTHER, HOME));
        assertThat(lastSent().meeting().floorRequests()).isEmpty();
        assertThat(lastSent().meeting().attendees()).containsExactly(OWNER);
    }

    @Test
    @DisplayName("다른 사람이 연설하는 동안에도 끝내기는 연 사람만 하고, 연 사람이 나가면 회의가 끝난다")
    void hostStillOwnsMeeting() {
        startRunning(MEMBER);
        giveFloorTo(MEMBER);

        send(MEMBER, MeetingAction.END);
        assertThat(meetings.current(HOME).meeting()).isNotNull();

        send(OWNER, MeetingAction.LEAVE);
        assertThat(lastSent().meeting()).isNull();
    }

    /** OWNER가 열고 이 사람들이 참석해 진행 중인 회의. */
    private void startRunning(Long... attendees) {
        send(OWNER, MeetingAction.START);
        for (Long userId : attendees) {
            send(userId, MeetingAction.JOIN);
        }
        send(OWNER, MeetingAction.PROCEED);
    }

    /** 연 사람이 연설하는 중에 이 사람이 요청해 발언권을 받는다. */
    private void giveFloorTo(Long userId) {
        send(userId, MeetingAction.REQUEST_FLOOR);
        send(OWNER, MeetingAction.ACCEPT_FLOOR, userId);
    }

    private void send(Long userId, MeetingAction action) {
        send(userId, action, null);
    }

    private void send(Long userId, MeetingAction action, Long targetUserId) {
        meetings.handle(userId, HOME, action, targetUserId);
    }

    /** 연 사람만 참석해 모으는 중인 회의. */
    private static MeetingState gathering(Long hostId) {
        return new MeetingState(hostId, hostId, MeetingPhase.GATHERING, List.of(hostId), List.of());
    }

    @Test
    @DisplayName("호출 횟수를 넘은 사람의 요청은 버리고, 사용자별로 island-meeting 이름으로 센다")
    void dropsRequestsOverLimit() {
        send(OWNER, MeetingAction.START);
        clearInvocations(messaging);
        given(rateLimiter.tryAcquire(eq(IslandMeetings.RATE_LIMIT_NAME), eq("user:" + MEMBER), any()))
                .willReturn(false);

        send(MEMBER, MeetingAction.JOIN);

        assertThat(meetings.current(HOME).meeting().attendees()).containsExactly(OWNER);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("섬에 들어와 있지 않은 사람의 요청은 호출 횟수로 세지 않는다")
    void doesNotCountRequestsFromOutside() {
        given(presence.isIn(MEMBER, HOME)).willReturn(false);

        send(MEMBER, MeetingAction.JOIN);

        verify(rateLimiter, never()).tryAcquire(any(), eq("user:" + MEMBER), any());
    }

    /** 그 섬에 마지막으로 알린 회의 상태. */
    private MeetingEvent lastSent() {
        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(messaging, org.mockito.Mockito.atLeastOnce()).convertAndSend(eq(TOPIC), sent.capture());
        return (MeetingEvent) sent.getValue();
    }
}
