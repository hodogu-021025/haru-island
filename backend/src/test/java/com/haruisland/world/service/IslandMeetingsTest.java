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
        meetings.handle(OWNER, HOME, MeetingAction.START);

        assertThat(lastSent().meeting()).isEqualTo(new MeetingState(OWNER, MeetingPhase.GATHERING, List.of(OWNER)));
        assertThat(meetings.current(HOME).meeting()).isEqualTo(lastSent().meeting());
    }

    @Test
    @DisplayName("누가 열든 그 사람이 연 사람이 되고, 다른 사람은 진행하거나 끝내지 못한다")
    void memberStarts() {
        meetings.handle(MEMBER, HOME, MeetingAction.START);

        assertThat(lastSent().meeting()).isEqualTo(new MeetingState(MEMBER, MeetingPhase.GATHERING, List.of(MEMBER)));

        clearInvocations(messaging);
        meetings.handle(OWNER, HOME, MeetingAction.PROCEED);
        meetings.handle(OWNER, HOME, MeetingAction.END);

        assertThat(meetings.current(HOME).meeting())
                .isEqualTo(new MeetingState(MEMBER, MeetingPhase.GATHERING, List.of(MEMBER)));
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("그 섬에 들어와 있지 않으면 열지 못하고 아무것도 알리지 않는다")
    void onlyPresentStarts() {
        given(presence.isIn(OWNER, HOME)).willReturn(false);
        meetings.handle(OWNER, HOME, MeetingAction.START);

        assertThat(meetings.current(HOME).meeting()).isNull();
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("이미 열려 있으면 누가 다시 열어도 바뀌지 않고 알리지 않는다")
    void startIsIdempotent() {
        meetings.handle(OWNER, HOME, MeetingAction.START);
        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);
        clearInvocations(messaging);

        meetings.handle(OWNER, HOME, MeetingAction.START);
        meetings.handle(OTHER, HOME, MeetingAction.START);

        assertThat(meetings.current(HOME).meeting().hostId()).isEqualTo(OWNER);
        assertThat(meetings.current(HOME).meeting().attendees()).containsExactly(OWNER, MEMBER);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("참석하면 참석한 순서대로 들어가고, 두 번 참석해도 한 번만 알린다")
    void joinAddsOnce() {
        meetings.handle(OWNER, HOME, MeetingAction.START);
        meetings.handle(OTHER, HOME, MeetingAction.JOIN);
        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);
        clearInvocations(messaging);

        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);

        assertThat(meetings.current(HOME).meeting().attendees()).containsExactly(OWNER, OTHER, MEMBER);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("회의가 없으면 참석·나가기·진행·끝내기는 아무 일도 하지 않는다")
    void nothingWithoutMeeting() {
        for (MeetingAction action :
                List.of(MeetingAction.JOIN, MeetingAction.LEAVE, MeetingAction.PROCEED, MeetingAction.END)) {
            meetings.handle(OWNER, HOME, action);
        }

        assertThat(meetings.current(HOME).meeting()).isNull();
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("참석한 사람이 나가면 참석에서 빠지고, 참석하지 않은 사람이 나가면 알리지 않는다")
    void attendeeLeaves() {
        meetings.handle(OWNER, HOME, MeetingAction.START);
        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);

        meetings.handle(MEMBER, HOME, MeetingAction.LEAVE);
        assertThat(lastSent().meeting().attendees()).containsExactly(OWNER);

        clearInvocations(messaging);
        meetings.handle(OTHER, HOME, MeetingAction.LEAVE);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("진행과 끝내기는 연 사람만 한다")
    void onlyHostProceedsAndEnds() {
        meetings.handle(OWNER, HOME, MeetingAction.START);
        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);

        meetings.handle(MEMBER, HOME, MeetingAction.PROCEED);
        meetings.handle(MEMBER, HOME, MeetingAction.END);
        assertThat(meetings.current(HOME).meeting().phase()).isEqualTo(MeetingPhase.GATHERING);

        meetings.handle(OWNER, HOME, MeetingAction.PROCEED);
        assertThat(lastSent().meeting().phase()).isEqualTo(MeetingPhase.RUNNING);

        meetings.handle(OWNER, HOME, MeetingAction.END);
        assertThat(lastSent().meeting()).isNull();
        assertThat(meetings.current(HOME).meeting()).isNull();
    }

    @Test
    @DisplayName("연 사람이 나가기를 보내도 회의가 끝난다")
    void hostLeavingEnds() {
        meetings.handle(OWNER, HOME, MeetingAction.START);
        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);

        meetings.handle(OWNER, HOME, MeetingAction.LEAVE);

        assertThat(lastSent().meeting()).isNull();
    }

    @Test
    @DisplayName("연 사람이 섬에서 퇴장하면 회의가 끝나고, 참석한 사람이 퇴장하면 참석에서 빠진다")
    void leavingIslandUpdatesMeeting() {
        meetings.handle(OWNER, HOME, MeetingAction.START);
        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);

        meetings.onIslandLeft(new IslandLeftEvent(MEMBER, HOME));
        assertThat(lastSent().meeting().attendees()).containsExactly(OWNER);

        meetings.onIslandLeft(new IslandLeftEvent(OWNER, HOME));
        assertThat(lastSent().meeting()).isNull();
    }

    @Test
    @DisplayName("다른 섬에서 퇴장한 것은 이 섬의 회의를 바꾸지 않는다")
    void leavingOtherIslandIsIgnored() {
        meetings.handle(OWNER, HOME, MeetingAction.START);
        clearInvocations(messaging);

        meetings.onIslandLeft(new IslandLeftEvent(OWNER, 99L));

        assertThat(meetings.current(HOME).meeting()).isNotNull();
        verify(messaging, never()).convertAndSend(any(String.class), any(Object.class));
    }

    @Test
    @DisplayName("확인과 넣기 사이에 섬에서 퇴장했으면 넣은 참석을 다시 뺀다")
    void removesAttendeeWhoLeftMeanwhile() {
        meetings.handle(OWNER, HOME, MeetingAction.START);
        // 처음 확인에는 섬에 있고, 넣은 뒤 다시 보면 없다.
        given(presence.isIn(MEMBER, HOME)).willReturn(true, false);

        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);

        assertThat(meetings.current(HOME).meeting().attendees()).containsExactly(OWNER);
    }

    @Test
    @DisplayName("번호는 상태가 바뀔 때마다 커지고, 스냅샷의 번호는 마지막으로 알린 번호와 같다")
    void seqGrowsWithEachChange() {
        long before = meetings.current(HOME).seq();

        meetings.handle(OWNER, HOME, MeetingAction.START);
        long started = lastSent().seq();
        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);

        assertThat(started).isGreaterThan(before);
        assertThat(lastSent().seq()).isGreaterThan(started);
        assertThat(meetings.current(HOME).seq()).isEqualTo(lastSent().seq());
    }

    @Test
    @DisplayName("연 사람이 확인과 넣기 사이에 섬에서 퇴장했으면 연 회의를 다시 끝낸다")
    void endsMeetingWhoseHostLeftMeanwhile() {
        // 처음 확인에는 섬에 있고, 연 뒤 다시 보면 없다.
        given(presence.isIn(OWNER, HOME)).willReturn(true, false);

        meetings.handle(OWNER, HOME, MeetingAction.START);

        assertThat(meetings.current(HOME).meeting()).isNull();
        assertThat(lastSent().meeting()).isNull();
    }

    @Test
    @DisplayName("호출 횟수를 넘은 사람의 요청은 버리고, 사용자별로 island-meeting 이름으로 센다")
    void dropsRequestsOverLimit() {
        meetings.handle(OWNER, HOME, MeetingAction.START);
        clearInvocations(messaging);
        given(rateLimiter.tryAcquire(eq(IslandMeetings.RATE_LIMIT_NAME), eq("user:" + MEMBER), any()))
                .willReturn(false);

        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);

        assertThat(meetings.current(HOME).meeting().attendees()).containsExactly(OWNER);
        verify(messaging, never()).convertAndSend(eq(TOPIC), any(Object.class));
    }

    @Test
    @DisplayName("섬에 들어와 있지 않은 사람의 요청은 호출 횟수로 세지 않는다")
    void doesNotCountRequestsFromOutside() {
        given(presence.isIn(MEMBER, HOME)).willReturn(false);

        meetings.handle(MEMBER, HOME, MeetingAction.JOIN);

        verify(rateLimiter, never()).tryAcquire(any(), eq("user:" + MEMBER), any());
    }

    /** 그 섬에 마지막으로 알린 회의 상태. */
    private MeetingEvent lastSent() {
        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(messaging, org.mockito.Mockito.atLeastOnce()).convertAndSend(eq(TOPIC), sent.capture());
        return (MeetingEvent) sent.getValue();
    }
}
