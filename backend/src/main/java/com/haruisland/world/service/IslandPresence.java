package com.haruisland.world.service;

import com.haruisland.auth.AvatarLook;
import com.haruisland.world.IslandLeftEvent;
import com.haruisland.world.dto.Pose;
import com.haruisland.world.dto.PresenceEvent;
import com.haruisland.world.dto.PresentUser;
import com.haruisland.world.dto.UserPose;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

/**
 * 누가 어느 섬에 들어가 있고 마지막 위치와 생김새(캐릭터·펫)가 어떤지 (specs/world.md의 입장·퇴장과 좌표 정리).
 *
 * <ul>
 *   <li>연결이 끊기면 바로 지우지 않고 5초 기다린다. 그 안에 다시 붙으면 아무 알림도 보내지 않는다 (잠깐 끊겼다 붙을 때 깜빡임 방지).
 *   <li>서버가 일부러 끊은 경우(로그아웃, 섬에서 내보냄 등)는 기다리지 않고 바로 퇴장시킨다.
 *   <li>접속자를 지우는 곳은 {@link #remove} 하나뿐이다. 여러 곳에서 지우면 빠뜨리기 쉽고, 빠진 항목은 새로 들어온 사람에게 유령 아바타로
 *       보인다.
 *   <li>이동은 한 사람당 초당 {@value #MOVE_PER_SECOND}번까지만 중계한다 ({@link #move}). 남은 횟수는 섬을 옮겨도 이어지고, 섬을 아주
 *       떠날 때만 지운다.
 * </ul>
 *
 * <p>상태 변경은 이 객체 하나로 잠근다. 친구끼리 쓰는 섬이라 접속자가 많지 않다.
 *
 * <p>입장·퇴장·생김새 알림({@code JOIN}·{@code LEAVE}·{@code LOOK})은 상태를 바꾼 잠금 안에서 보낸다. 잠금 밖에서 보내면 퇴장 대기가 끝나는
 * 순간 그 사람이 다시 들어올 때, 먼저 지운 쪽의 {@code LEAVE}가 뒤에 넣은 쪽의 {@code JOIN}보다 늦게 나갈 수 있다. 그러면 다른 사람 화면에서
 * 그 사람이 사라진 채로 남는다. 보내기는 브로커의 내보내기 큐에 넣는 것까지라 잠금을 오래 잡지 않는다. 이동은 순서가 어긋나도 받는 쪽이
 * {@code seq}로 거르고 목록에 없는 사람의 이동은 버리므로 잠금 밖에서 보낸다.
 *
 * <p>서버 1대 기준이라 메모리에 둔다. 서버를 여러 대로 늘리면 Redis로 옮겨야 한다.
 */
@Component
public class IslandPresence {

    static final Duration LEAVE_DELAY = Duration.ofSeconds(5);

    /**
     * 한 사람의 이동을 초당 이만큼까지 중계한다. 고친 클라이언트가 더 자주 보내도 섬 사람 모두에게 그대로 퍼지지 않게 한다.
     *
     * <p>프론트는 걷는 동안 초당 10번에, 걷기·멈춤이 바뀔 때마다 간격을 기다리지 않고 한 번씩 더 보낸다. 그래서 1초에 N번 걷다 멈추면 최대
     * 2N + 10번이다. 20이면 키를 1초에 6번 넘게 톡톡 누르는 사람도 걸리고, 그때 버려진 마지막 멈춤은 다시 가지 않아 다른 사람 화면에서 걷는 채로
     * 멈춘다. 30이면 1초에 10번 넘게 눌러야 걸린다.
     */
    static final int MOVE_PER_SECOND = 30;

    private final SimpMessageSendingOperations messaging;
    private final TaskScheduler scheduler;

    /** userId → 지금 들어가 있는 섬, 마지막 위치, 생김새. 이 객체로 잠그고 쓴다. */
    private final Map<Long, Present> present = new HashMap<>();

    /** userId → 퇴장 대기 타이머. 이 객체로 잠그고 쓴다. */
    private final Map<Long, LeaveTimer> leaveTimers = new HashMap<>();

    /**
     * userId → 이동 중계에 남은 횟수. 이 객체로 잠그고 쓴다.
     *
     * <p>섬을 옮기거나 섬 화면을 떠날 때({@link #leave})는 지우지 않고, 연결이 끝날 때({@link #leaveNow}, 5초 퇴장 대기 끝)만 지운다.
     * 그때 지우면 두 섬을 번갈아 들어가거나 나갔다 들어오는 것만으로 남은 횟수가 매번 가득 차서 제한을 피할 수 있다.
     */
    private final Map<Long, MoveBudget> moveBudgets = new HashMap<>();

    /** 퇴장이 확정되면 {@link IslandLeftEvent}를 낸다 (음성·화상 방에서 내보내기 등). */
    private final ApplicationEventPublisher events;

    /** 퇴장 대기는 STOMP heartbeat에 쓰는 스케줄러를 같이 쓴다. */
    public IslandPresence(
            SimpMessageSendingOperations messaging,
            @Qualifier("messageBrokerTaskScheduler") TaskScheduler scheduler,
            ApplicationEventPublisher events) {
        this.messaging = messaging;
        this.scheduler = scheduler;
        this.events = events;
    }

    /**
     * 섬에 들어간다. 멤버 확인은 부르는 쪽이 먼저 한다.
     *
     * <ul>
     *   <li>이미 그 섬에 있으면(5초 안에 다시 붙음) 알림 없이 위치를 그대로 둔다. 끊긴 사이 생김새가 바뀌었으면 {@code LOOK}만 보낸다.
     *   <li>다른 섬에 있었으면 그 섬에 {@code LEAVE}를 보낸다. 아바타는 한 번에 한 섬에만 있다.
     *   <li>새로 들어왔으면 그 섬에 생김새를 담아 {@code JOIN}을 보낸다.
     * </ul>
     *
     * @param avatar 들어오는 사람의 캐릭터와 펫 (방금 DB에서 읽은 값)
     * @return 들어간 뒤 그 섬에 있는 사람 모두의 위치와 생김새 (자신 포함)
     */
    public List<PresentUser> enter(Long userId, Long islandId, AvatarLook avatar) {
        synchronized (this) {
            cancelLeaveTimerLocked(userId);
            Present before = present.get(userId);
            if (before == null || !before.islandId().equals(islandId)) {
                if (before != null) {
                    publishLeave(userId, remove(userId));
                }
                present.put(userId, new Present(islandId, null, avatar));
                messaging.convertAndSend(presenceTopic(islandId), PresenceEvent.join(userId, avatar));
            } else if (!avatar.equals(before.avatar())) {
                present.put(userId, new Present(islandId, before.pose(), avatar));
                messaging.convertAndSend(presenceTopic(islandId), PresenceEvent.look(userId, avatar));
            }
            return present.entrySet().stream()
                    .filter(entry -> entry.getValue().islandId().equals(islandId))
                    .map(entry -> PresentUser.of(
                            entry.getKey(),
                            entry.getValue().pose(),
                            entry.getValue().avatar()))
                    .toList();
        }
    }

    /**
     * 생김새(캐릭터·펫)가 바뀌었다. 섬에 들어가 있으면 저장하고 그 섬에 {@code LOOK}을 보낸다. 섬에 없거나 같은 값이면 아무것도 하지 않는다.
     *
     * <p>퇴장 대기 중(끊긴 지 5초 안)이어도 섬에 있는 것으로 보고 알린다. 다시 붙었을 때 다른 사람 화면이 이미 바뀐 모습이게 하기 위해서다.
     *
     * @return 알렸으면 true
     */
    public boolean changeLook(Long userId, AvatarLook avatar) {
        synchronized (this) {
            Present now = present.get(userId);
            if (now == null || avatar.equals(now.avatar())) {
                return false;
            }
            present.put(userId, new Present(now.islandId(), now.pose(), avatar));
            messaging.convertAndSend(presenceTopic(now.islandId()), PresenceEvent.look(userId, avatar));
            return true;
        }
    }

    /**
     * 위치를 저장하고 그 섬에 중계한다. 보낸 사람이 지금 들어가 있는 섬이 아니면 버린다 (specs/world.md).
     *
     * <p>초당 10번씩 오는 메시지라 DB로 멤버를 확인하지 않는다. 들어올 때 확인했고, 섬에서 내보내지면 연결이 끊기며 바로 퇴장된다.
     *
     * <p>{@code seq}로 거르지 않고 마지막에 받은 것을 저장한다. 새로고침하면 프론트의 {@code seq}가 처음부터 다시 시작할 수 있어서, 서버가
     * 거르면 그 사람의 이동이 한동안 막힌다. 늦게 온 옛 위치는 받는 쪽이 {@code seq}로 거른다.
     *
     * <p>한 사람당 초당 {@value #MOVE_PER_SECOND}번을 넘으면 저장도 중계도 하지 않고 버린다. 한 번에 몰려와도 {@value #MOVE_PER_SECOND}번까지는
     * 받고, 그 뒤로는 1초에 {@value #MOVE_PER_SECOND}번 꼴로 다시 받는다. 정상 프론트는 넘지 않아서 멈출 때 보내는 마지막 위치를 잃지 않는다.
     *
     * @return 중계했으면 true
     */
    public boolean move(Long userId, Long islandId, Pose pose) {
        synchronized (this) {
            Present now = present.get(userId);
            if (now == null || !now.islandId().equals(islandId) || !takeMoveLocked(userId)) {
                return false;
            }
            present.put(userId, new Present(islandId, pose, now.avatar()));
        }
        messaging.convertAndSend(moveTopic(islandId), UserPose.of(userId, pose));
        return true;
    }

    /**
     * 그 사람이 지금 그 섬에 들어가 있는지. 이동 중계({@link #move})와 같은 기준이다.
     *
     * <p>연결이 끊겨 퇴장 대기 중(5초 안)이어도 들어가 있는 것으로 본다. 그동안은 끊긴 연결이라 그 사람이 메시지를 보낼 수 없다.
     */
    public boolean isIn(Long userId, Long islandId) {
        synchronized (this) {
            Present now = present.get(userId);
            return now != null && now.islandId().equals(islandId);
        }
    }

    /**
     * 지금 섬에 들어가 있는 사람 모두와 그 섬 (userId → islandId). 관리자 "현재 접속자"에 쓴다. 연결이 끊겨 퇴장 대기 중(5초 안)인 사람도
     * 넣는다 ({@link #isIn}과 같은 기준).
     */
    public Map<Long, Long> islandsByUser() {
        synchronized (this) {
            Map<Long, Long> islands = new HashMap<>();
            present.forEach((userId, now) -> islands.put(userId, now.islandId()));
            return islands;
        }
    }

    /** 그 사람이 어느 섬에든 들어가 있는지 (퇴장 대기 중 포함). */
    public boolean isPresent(Long userId) {
        synchronized (this) {
            return present.containsKey(userId);
        }
    }

    /**
     * 그 섬에서 그 사람으로부터 땅 위 거리(x·z)가 반경 이하인 사람들. 근접 말풍선을 받을 사람을 고를 때 쓴다.
     *
     * <ul>
     *   <li>그 사람 자신은 넣지 않는다.
     *   <li>그 사람이 그 섬에 없거나, 들어온 뒤 첫 위치를 아직 보내지 않아 서버가 위치를 모르면 빈 목록이다.
     *   <li>첫 위치를 아직 보내지 않은 다른 사람도 넣지 않는다. 반경 밖일 수도 있는 사람에게 보내지 않으려는 것이다.
     *   <li>연결이 끊겨 퇴장 대기 중(5초 안)인 사람도 넣는다. {@link #isIn}과 같은 기준이다.
     * </ul>
     *
     * @param radiusMeters 이 거리까지 넣는다 (같으면 넣음)
     */
    public List<Long> nearby(Long userId, Long islandId, double radiusMeters) {
        synchronized (this) {
            Present me = present.get(userId);
            if (me == null || !me.islandId().equals(islandId) || me.pose() == null) {
                return List.of();
            }
            double limit = radiusMeters * radiusMeters;
            return present.entrySet().stream()
                    .filter(entry -> !entry.getKey().equals(userId))
                    .filter(entry -> entry.getValue().islandId().equals(islandId))
                    .filter(entry -> entry.getValue().pose() != null)
                    .filter(entry -> squaredDistance(me.pose(), entry.getValue().pose()) <= limit)
                    .map(Map.Entry::getKey)
                    .toList();
        }
    }

    private static double squaredDistance(Pose a, Pose b) {
        double dx = a.x() - b.x();
        double dz = a.z() - b.z();
        return dx * dx + dz * dz;
    }

    /**
     * 연결이 끊겼다. 섬에 들어가 있었으면 5초 뒤 퇴장시킨다. 이미 기다리는 중이면 처음부터 다시 센다.
     *
     * <p>섬 화면을 떠난 뒤({@link #leave}) 끊겼으면 섬에는 없고 이동 남은 횟수만 있다. 이때도 5초 뒤에 지운다.
     */
    public void startLeaveTimer(Long userId) {
        synchronized (this) {
            if (!present.containsKey(userId) && !moveBudgets.containsKey(userId)) {
                return;
            }
            cancelLeaveTimerLocked(userId);
            LeaveTimer timer = new LeaveTimer();
            leaveTimers.put(userId, timer);
            // 스케줄러는 자기 시계로 시각을 잰다. AppTime 시계는 테스트에서 고정할 수 있어 여기 쓰면 타이머가 어긋난다.
            timer.future = scheduler.schedule(
                    () -> leaveAfterWait(userId, timer),
                    scheduler.getClock().instant().plus(LEAVE_DELAY));
        }
    }

    /** 다시 연결됐다. 퇴장 대기 중이면 취소한다 (퇴장·입장 알림 없음). */
    public void cancelLeaveTimer(Long userId) {
        synchronized (this) {
            cancelLeaveTimerLocked(userId);
        }
    }

    /**
     * 사용자가 섬 화면을 떠났다 (연결은 그대로). 기다리지 않고 바로 퇴장시킨다. 섬에 없으면 아무것도 하지 않는다.
     *
     * <p>이동 남은 횟수는 지우지 않는다. 지우면 퇴장과 입장을 번갈아 보내는 것만으로 제한을 피할 수 있다 ({@link #moveBudgets}). 남은
     * 횟수는 연결이 끊긴 뒤 {@link #startLeaveTimer}가 지운다.
     */
    public void leave(Long userId) {
        synchronized (this) {
            cancelLeaveTimerLocked(userId);
            publishLeave(userId, remove(userId));
        }
    }

    /** 서버가 연결을 일부러 끊었다. 기다리지 않고 바로 퇴장시킨다. 섬에 없으면 아무것도 하지 않는다. */
    public void leaveNow(Long userId) {
        synchronized (this) {
            cancelLeaveTimerLocked(userId);
            moveBudgets.remove(userId);
            publishLeave(userId, remove(userId));
        }
    }

    /** 5초가 지났다. 그동안 취소되거나 새 타이머로 바뀌지 않았을 때만 퇴장시킨다. */
    private void leaveAfterWait(Long userId, LeaveTimer timer) {
        synchronized (this) {
            if (!leaveTimers.remove(userId, timer)) {
                return;
            }
            moveBudgets.remove(userId);
            publishLeave(userId, remove(userId));
        }
    }

    /**
     * 섬을 떠나는 사람을 지운다. 접속자를 지우는 유일한 곳이다. 잠금 안에서 부른다.
     *
     * <p>이동 남은 횟수는 여기서 지우지 않는다. 다른 섬으로 옮길 때도 여기를 지나기 때문이다 ({@link #moveBudgets}).
     */
    private Present remove(Long userId) {
        return present.remove(userId);
    }

    /**
     * 이동 한 번을 쓴다. 남은 횟수는 지난 시간만큼 초당 {@value #MOVE_PER_SECOND}번 꼴로 다시 차고 {@value #MOVE_PER_SECOND}번을 넘지
     * 않는다. 남은 것이 없으면 false. 잠금 안에서 부른다.
     */
    private boolean takeMoveLocked(Long userId) {
        // 퇴장 대기와 같은 스케줄러 시계를 쓴다 (AppTime 시계는 테스트에서 고정될 수 있음).
        long nowMillis = scheduler.getClock().millis();
        MoveBudget budget = moveBudgets.computeIfAbsent(userId, id -> new MoveBudget(MOVE_PER_SECOND, nowMillis));
        double refilled = (nowMillis - budget.atMillis) * MOVE_PER_SECOND / 1000.0;
        budget.tokens = Math.min(MOVE_PER_SECOND, budget.tokens + Math.max(0, refilled));
        budget.atMillis = nowMillis;
        if (budget.tokens < 1) {
            return false;
        }
        budget.tokens -= 1;
        return true;
    }

    private void cancelLeaveTimerLocked(Long userId) {
        LeaveTimer timer = leaveTimers.remove(userId);
        if (timer != null && timer.future != null) {
            timer.future.cancel(false);
        }
    }

    /**
     * 지운 사람이 있으면 그 섬에 {@code LEAVE}를 보내고 {@link IslandLeftEvent}를 낸다. 잠금 안에서 부른다.
     *
     * <p>퇴장이 확정되는 곳(서버가 끊음, 5초 대기 끝, 다른 섬으로 옮김)이 모두 여기를 지나므로 이벤트도 여기서 한 번만 낸다. 받는 쪽은 잠금 안에서
     * 불리므로 오래 걸리는 일을 다른 스레드로 넘긴다.
     */
    private void publishLeave(Long userId, Present removed) {
        if (removed != null) {
            messaging.convertAndSend(presenceTopic(removed.islandId()), PresenceEvent.leave(userId));
            events.publishEvent(new IslandLeftEvent(userId, removed.islandId()));
        }
    }

    static String presenceTopic(Long islandId) {
        return "/topic/island/" + islandId + "/presence";
    }

    static String moveTopic(Long islandId) {
        return "/topic/island/" + islandId + "/move";
    }

    /**
     * @param islandId 지금 들어가 있는 섬
     * @param pose 마지막 위치. 들어온 뒤 아직 움직이지 않았으면 null
     * @param avatar 캐릭터와 펫. 들어올 때 읽고, 바뀌면 {@link #changeLook}으로 고친다
     */
    record Present(Long islandId, Pose pose, AvatarLook avatar) {}

    /** 타이머마다 다른 객체라서, 끝난 타이머가 그 뒤에 새로 건 타이머를 지우지 않는다. */
    private static final class LeaveTimer {
        private ScheduledFuture<?> future;
    }

    /** 이동 중계에 남은 횟수와 마지막으로 센 시각. */
    private static final class MoveBudget {
        private double tokens;
        private long atMillis;

        private MoveBudget(double tokens, long atMillis) {
            this.tokens = tokens;
            this.atMillis = atMillis;
        }
    }
}
