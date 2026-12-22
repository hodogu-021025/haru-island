package com.haruisland.world.service;

import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.world.IslandLeftEvent;
import com.haruisland.world.domain.MeetingAction;
import com.haruisland.world.domain.MeetingPhase;
import com.haruisland.world.dto.MeetingEvent;
import com.haruisland.world.dto.MeetingState;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;

/**
 * 섬마다 열려 있는 회의 (specs/world.md "회의 알림과 참석"). 섬에 들어와 있는 누군가 열면 그 섬의 다른 사람들에게 알리고, 누가 참석했는지,
 * 모으는 중인지 진행 중인지, 지금 누가 연설하는지를 들고 있는다.
 *
 * <ul>
 *   <li>섬에 들어와 있는 사람의 요청만 받는다 ({@link IslandPresence#isIn}). 섬장이 아니어도 열 수 있고, 진행·끝내기는 연 사람만 한다. 맞지 않는
 *       요청은 에러 없이 버린다: 화면은 받은 상태대로만 버튼을 보여 주므로, 버려지는 것은 늦게 도착했거나 고친 클라이언트의 요청이다.
 *   <li>연설하는 사람(발표자)은 처음에 연 사람이고, 진행 중에 참석자가 발언권을 요청해 지금 연설하는 사람이 수락하면 바뀐다. 연 사람은
 *       언제든 발언권을 가져온다. 연설하던 사람이 회의에서 빠지면 연 사람에게 돌아간다.
 *   <li>상태가 바뀔 때마다 그 섬에 상태 전체를 보낸다 ({@link MeetingEvent}). 바뀌지 않는 요청(이미 참석함 등)은 보내지 않는다.
 *   <li>연 사람이 섬에서 퇴장하면({@link IslandLeftEvent}: 5초 대기가 끝남, 섬 화면을 떠남, 섬을 옮김, 내보내짐) 회의를 끝낸다. 참석한
 *       사람이 퇴장하면 참석에서 뺀다. 새로고침처럼 5초 안에 다시 붙으면 퇴장이 아니라 그대로 이어진다.
 *   <li>한 사람의 요청은 {@code app.rate-limit.island-meeting}(10초에 20번)까지만 받고, 넘으면 버린다. 참석과 나가기를 번갈아 보내 섬
 *       사람 모두에게 알림을 퍼붓지 못하게 한다. 섬을 나갔다 들어와도 센 횟수는 이어진다 (Redis에 사용자별로 센다).
 * </ul>
 *
 * <p>상태 변경은 이 객체 하나로 잠그고, 알림도 그 안에서 보낸다 (보낸 순서가 바뀐 순서와 같게, {@link IslandPresence}와 같은 방식).
 * 잠금 안에서는 {@link IslandPresence}를 부르지 않는다: 퇴장 이벤트는 접속자 목록의 잠금 안에서 오므로, 반대 순서로 잠그면 서로
 * 기다리다 멈춘다. Redis로 세는 호출 횟수도 잠금 밖에서 한다.
 *
 * <p>서버 1대 기준이라 메모리에 둔다 ({@link IslandPresence}와 같음). 서버를 다시 켜면 회의는 사라진다.
 */
@Component
public class IslandMeetings {

    static final String RATE_LIMIT_NAME = "island-meeting";

    private final SimpMessageSendingOperations messaging;
    private final IslandPresence presence;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;

    /** islandId → 열려 있는 회의. 이 객체로 잠그고 쓴다. */
    private final Map<Long, Meeting> meetings = new HashMap<>();

    /** 회의 상태를 바꿀 때마다 1씩 커진다. 이 객체로 잠그고 쓴다. */
    private long seq;

    public IslandMeetings(
            SimpMessageSendingOperations messaging,
            IslandPresence presence,
            RateLimiter rateLimiter,
            RateLimitProperties rateLimits) {
        this.messaging = messaging;
        this.presence = presence;
        this.rateLimiter = rateLimiter;
        this.rateLimits = rateLimits;
    }

    /**
     * 섬에 들어와 있는 사람의 회의 요청을 처리한다. 받을 수 없는 요청은 버린다.
     *
     * @param targetUserId 발언권을 넘기거나 거절할 사람. 다른 요청에서는 보지 않는다 (null이어도 된다)
     */
    public void handle(Long userId, Long islandId, MeetingAction action, Long targetUserId) {
        if (!presence.isIn(userId, islandId)) {
            return;
        }
        // 보낸 사람을 확인한 바로 뒤에 센다 (쓰는 중 알림과 같은 순서). 받아들이지 않을 요청도 센다.
        if (!rateLimiter.tryAcquire(RATE_LIMIT_NAME, "user:" + userId, rateLimits.islandMeeting())) {
            return;
        }
        switch (action) {
            case START -> start(userId, islandId);
            case JOIN -> join(userId, islandId);
            case LEAVE -> leave(userId, islandId);
            case PROCEED -> proceed(userId, islandId);
            case END -> end(userId, islandId);
            case REQUEST_FLOOR -> requestFloor(userId, islandId);
            case CANCEL_FLOOR -> cancelFloor(userId, islandId);
            case ACCEPT_FLOOR -> acceptFloor(userId, islandId, targetUserId);
            case DECLINE_FLOOR -> declineFloor(userId, islandId, targetUserId);
            case RETURN_FLOOR -> returnFloor(userId, islandId);
        }
        // 확인과 넣기 사이에 퇴장했으면 퇴장 이벤트가 먼저 지나가서 넣은 것이 남는다. 넣은 뒤 한 번 더 보고 뺀다.
        if ((action == MeetingAction.START || action == MeetingAction.JOIN) && !presence.isIn(userId, islandId)) {
            leave(userId, islandId);
        }
    }

    /** 그 섬 회의의 현재 상태. 입장 스냅샷에 넣는다. */
    public MeetingEvent current(Long islandId) {
        synchronized (this) {
            return new MeetingEvent(seq, stateOf(meetings.get(islandId)));
        }
    }

    /** 잠금(접속자 목록) 안에서 불린다. 연 사람이 퇴장했으면 회의를 끝내고, 참석한 사람이면 참석에서 뺀다. */
    @EventListener
    public void onIslandLeft(IslandLeftEvent event) {
        leave(event.userId(), event.islandId());
    }

    /** 섬에 들어와 있는 사람이면 누구나 연다 (섬장이 아니어도). 연 사람이 그 회의의 발표자가 된다. */
    private void start(Long userId, Long islandId) {
        synchronized (this) {
            if (meetings.containsKey(islandId)) {
                return;
            }
            meetings.put(islandId, new Meeting(userId));
            publish(islandId);
        }
    }

    private void join(Long userId, Long islandId) {
        synchronized (this) {
            Meeting meeting = meetings.get(islandId);
            if (meeting == null || !meeting.attendees.add(userId)) {
                return;
            }
            publish(islandId);
        }
    }

    private void leave(Long userId, Long islandId) {
        synchronized (this) {
            Meeting meeting = meetings.get(islandId);
            if (meeting == null) {
                return;
            }
            if (meeting.hostId.equals(userId)) {
                meetings.remove(islandId);
            } else if (!meeting.attendees.remove(userId)) {
                return;
            }
            meeting.floorRequests.remove(userId);
            // 연설하던 사람이 빠졌으면 단상이 비지 않게 연 사람에게 돌린다.
            if (meeting.presenterId.equals(userId)) {
                meeting.presenterId = meeting.hostId;
            }
            publish(islandId);
        }
    }

    private void proceed(Long userId, Long islandId) {
        synchronized (this) {
            Meeting meeting = meetings.get(islandId);
            if (meeting == null || !meeting.hostId.equals(userId) || meeting.phase == MeetingPhase.RUNNING) {
                return;
            }
            meeting.phase = MeetingPhase.RUNNING;
            publish(islandId);
        }
    }

    private void end(Long userId, Long islandId) {
        synchronized (this) {
            Meeting meeting = meetings.get(islandId);
            if (meeting == null || !meeting.hostId.equals(userId)) {
                return;
            }
            meetings.remove(islandId);
            publish(islandId);
        }
    }

    /** 진행 중인 회의의 참석자가 발언권을 요청한다. 이미 연설 중이거나, 요청하지 않고 가져올 수 있는 연 사람이면 받지 않는다. */
    private void requestFloor(Long userId, Long islandId) {
        synchronized (this) {
            Meeting meeting = meetings.get(islandId);
            if (meeting == null
                    || meeting.phase != MeetingPhase.RUNNING
                    || !meeting.attendees.contains(userId)
                    || meeting.presenterId.equals(userId)
                    || meeting.hostId.equals(userId)
                    || !meeting.floorRequests.add(userId)) {
                return;
            }
            publish(islandId);
        }
    }

    private void cancelFloor(Long userId, Long islandId) {
        synchronized (this) {
            Meeting meeting = meetings.get(islandId);
            if (meeting == null || !meeting.floorRequests.remove(userId)) {
                return;
            }
            publish(islandId);
        }
    }

    /** 지금 연설하는 사람이 요청한 사람에게 발언권을 넘긴다. 다른 요청은 그대로 두어 새로 연설하는 사람이 정한다. */
    private void acceptFloor(Long userId, Long islandId, Long targetUserId) {
        synchronized (this) {
            Meeting meeting = meetings.get(islandId);
            if (meeting == null || !meeting.presenterId.equals(userId) || !meeting.floorRequests.remove(targetUserId)) {
                return;
            }
            meeting.presenterId = targetUserId;
            publish(islandId);
        }
    }

    private void declineFloor(Long userId, Long islandId, Long targetUserId) {
        synchronized (this) {
            Meeting meeting = meetings.get(islandId);
            if (meeting == null || !meeting.presenterId.equals(userId) || !meeting.floorRequests.remove(targetUserId)) {
                return;
            }
            publish(islandId);
        }
    }

    /** 발언권을 연 사람에게 돌린다. 연설하는 사람이 마치거나 연 사람이 가져올 때이고, 이미 연 사람이 연설 중이면 아무 일도 없다. */
    private void returnFloor(Long userId, Long islandId) {
        synchronized (this) {
            Meeting meeting = meetings.get(islandId);
            if (meeting == null
                    || meeting.presenterId.equals(meeting.hostId)
                    || !(userId.equals(meeting.presenterId) || userId.equals(meeting.hostId))) {
                return;
            }
            meeting.presenterId = meeting.hostId;
            publish(islandId);
        }
    }

    /** 바뀐 상태를 그 섬에 보낸다. 잠금 안에서 부른다. */
    private void publish(Long islandId) {
        seq++;
        messaging.convertAndSend(meetingTopic(islandId), new MeetingEvent(seq, stateOf(meetings.get(islandId))));
    }

    private static MeetingState stateOf(Meeting meeting) {
        return meeting == null
                ? null
                : new MeetingState(
                        meeting.hostId,
                        meeting.presenterId,
                        meeting.phase,
                        List.copyOf(meeting.attendees),
                        List.copyOf(meeting.floorRequests));
    }

    static String meetingTopic(Long islandId) {
        return "/topic/island/" + islandId + "/meeting";
    }

    /** 열려 있는 회의 하나. 연 사람은 처음부터 참석해 있고 처음 연설하는 사람이다. */
    private static final class Meeting {
        private final Long hostId;
        private final Set<Long> attendees = new LinkedHashSet<>();
        /** 발언권을 요청하고 기다리는 사람들. 연설하는 사람과 연 사람은 들어가지 않는다. */
        private final Set<Long> floorRequests = new LinkedHashSet<>();

        private Long presenterId;
        private MeetingPhase phase = MeetingPhase.GATHERING;

        private Meeting(Long hostId) {
            this.hostId = hostId;
            this.presenterId = hostId;
            this.attendees.add(hostId);
        }
    }
}
