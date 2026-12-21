package com.haruisland.world.service;

import com.haruisland.island.IslandFacade;
import com.haruisland.world.IslandLeftEvent;
import com.haruisland.world.domain.MeetingAction;
import com.haruisland.world.domain.MeetingPhase;
import com.haruisland.world.dto.MeetingEvent;
import com.haruisland.world.dto.MeetingState;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;

/**
 * 섬마다 열려 있는 회의 (specs/world.md "회의 알림과 참석"). 섬장이 열면 그 섬에 들어와 있는 사람들에게 알리고, 누가 참석했는지와
 * 모으는 중인지 진행 중인지를 들고 있는다.
 *
 * <ul>
 *   <li>섬에 들어와 있는 사람의 요청만 받는다 ({@link IslandPresence#isIn}). 여는 것은 섬장만, 진행·끝내기는 연 사람만 한다. 맞지 않는
 *       요청은 에러 없이 버린다: 화면은 받은 상태대로만 버튼을 보여 주므로, 버려지는 것은 늦게 도착했거나 고친 클라이언트의 요청이다.
 *   <li>상태가 바뀔 때마다 그 섬에 상태 전체를 보낸다 ({@link MeetingEvent}). 바뀌지 않는 요청(이미 참석함 등)은 보내지 않는다.
 *   <li>연 사람이 섬에서 퇴장하면({@link IslandLeftEvent}: 5초 대기가 끝남, 섬을 옮김, 내보내짐) 회의를 끝낸다. 참석한 사람이 퇴장하면
 *       참석에서 뺀다. 새로고침처럼 5초 안에 다시 붙으면 퇴장이 아니라 그대로 이어진다.
 *   <li>한 사람의 요청은 {@value #REQUESTS_PER_WINDOW}번/{@value #WINDOW_MILLIS}ms까지만 받는다. 참석과 나가기를 번갈아 보내 섬 사람
 *       모두에게 알림을 퍼붓지 못하게 한다.
 * </ul>
 *
 * <p>상태 변경은 이 객체 하나로 잠그고, 알림도 그 안에서 보낸다 (보낸 순서가 바뀐 순서와 같게, {@link IslandPresence}와 같은 방식).
 * 잠금 안에서는 {@link IslandPresence}를 부르지 않는다: 퇴장 이벤트는 접속자 목록의 잠금 안에서 오므로, 반대 순서로 잠그면 서로
 * 기다리다 멈춘다. DB를 읽는 섬장 확인도 잠금 밖에서 한다.
 *
 * <p>서버 1대 기준이라 메모리에 둔다 ({@link IslandPresence}와 같음). 서버를 다시 켜면 회의는 사라진다.
 */
@Component
public class IslandMeetings {

    static final int REQUESTS_PER_WINDOW = 20;
    static final long WINDOW_MILLIS = 10_000;

    private final SimpMessageSendingOperations messaging;
    private final IslandPresence presence;
    private final IslandFacade islandFacade;
    private final Clock clock;

    /** islandId → 열려 있는 회의. 이 객체로 잠그고 쓴다. */
    private final Map<Long, Meeting> meetings = new HashMap<>();

    /** userId → 최근 요청 시각들 (오래된 것부터). 이 객체로 잠그고 쓴다. 퇴장하면 지운다. */
    private final Map<Long, Deque<Long>> recentRequests = new HashMap<>();

    /** 회의 상태를 바꿀 때마다 1씩 커진다. 이 객체로 잠그고 쓴다. */
    private long seq;

    public IslandMeetings(
            SimpMessageSendingOperations messaging, IslandPresence presence, IslandFacade islandFacade, Clock clock) {
        this.messaging = messaging;
        this.presence = presence;
        this.islandFacade = islandFacade;
        this.clock = clock;
    }

    /** 섬에 들어와 있는 사람의 회의 요청을 처리한다. 받을 수 없는 요청은 버린다. */
    public void handle(Long userId, Long islandId, MeetingAction action) {
        if (!presence.isIn(userId, islandId) || !takeRequest(userId)) {
            return;
        }
        switch (action) {
            case START -> start(userId, islandId);
            case JOIN -> join(userId, islandId);
            case LEAVE -> leave(userId, islandId);
            case PROCEED -> proceed(userId, islandId);
            case END -> end(userId, islandId);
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
        synchronized (this) {
            recentRequests.remove(event.userId());
        }
        leave(event.userId(), event.islandId());
    }

    private void start(Long userId, Long islandId) {
        if (!islandFacade.isOwner(islandId, userId)) {
            return;
        }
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

    /** 바뀐 상태를 그 섬에 보낸다. 잠금 안에서 부른다. */
    private void publish(Long islandId) {
        seq++;
        messaging.convertAndSend(meetingTopic(islandId), new MeetingEvent(seq, stateOf(meetings.get(islandId))));
    }

    /** 요청 한 번을 쓴다. 최근 {@value #WINDOW_MILLIS}ms 안에 {@value #REQUESTS_PER_WINDOW}번을 이미 썼으면 false. */
    private boolean takeRequest(Long userId) {
        long now = clock.millis();
        synchronized (this) {
            Deque<Long> recent = recentRequests.computeIfAbsent(userId, id -> new ArrayDeque<>());
            while (!recent.isEmpty() && now - recent.peekFirst() >= WINDOW_MILLIS) {
                recent.removeFirst();
            }
            if (recent.size() >= REQUESTS_PER_WINDOW) {
                return false;
            }
            recent.addLast(now);
            return true;
        }
    }

    private static MeetingState stateOf(Meeting meeting) {
        return meeting == null ? null : new MeetingState(meeting.hostId, meeting.phase, List.copyOf(meeting.attendees));
    }

    static String meetingTopic(Long islandId) {
        return "/topic/island/" + islandId + "/meeting";
    }

    /** 열려 있는 회의 하나. 연 사람은 처음부터 참석해 있다. */
    private static final class Meeting {
        private final Long hostId;
        private final Set<Long> attendees = new LinkedHashSet<>();
        private MeetingPhase phase = MeetingPhase.GATHERING;

        private Meeting(Long hostId) {
            this.hostId = hostId;
            this.attendees.add(hostId);
        }
    }
}
