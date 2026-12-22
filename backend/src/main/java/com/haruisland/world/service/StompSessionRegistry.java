package com.haruisland.world.service;

import com.haruisland.auth.AvatarLook;
import com.haruisland.common.time.AppTime;
import com.haruisland.common.websocket.StompPrincipal;
import com.haruisland.common.websocket.WebSocketSessions;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.world.dto.PresentUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * 사용자당 STOMP 연결 하나만 유지한다 (specs/world.md의 서버 세션 관리 규칙).
 *
 * <ul>
 *   <li>새 연결이 들어오면 같은 사용자의 기존 연결을 {@code REPLACED}(4003)로 닫는다. 프론트가 DISCONNECT를 못 보내고 사라져도
 *       서버에 연결이 남지 않는다.
 *   <li>연결이 끊기면, 지금 매핑된 연결이 끊긴 그 연결일 때만 매핑을 지우고 섬 퇴장 대기(5초)를 시작한다. 이미 새 연결로 바뀌었으면(밀려난
 *       연결) 그대로 둔다. 5초 안에 다시 붙으면 퇴장 대기를 취소한다 ({@link IslandPresence}).
 *   <li>1분마다 Access Token이 만료된 연결을 {@code TOKEN_EXPIRED}(4001)로 닫는다. 메시지를 받을 때의 확인은
 *       {@code StompAuthChannelInterceptor}가 하고, 여기서는 메시지를 보내지 않고 가만히 있는 연결을 잡는다.
 * </ul>
 *
 * <p>서버 1대 기준이라 매핑을 메모리에 둔다. 서버를 여러 대로 늘리면 Redis로 옮겨야 한다.
 */
@Component
public class StompSessionRegistry {

    static final Duration EXPIRY_CHECK_INTERVAL = Duration.ofMinutes(1);

    private final WebSocketSessions sessions;
    private final AppTime appTime;
    private final TaskScheduler scheduler;
    private final IslandPresence presence;
    private final SimpUserRegistry userRegistry;

    private final Map<Long, CurrentSession> current = new ConcurrentHashMap<>();

    /** 만료 확인은 STOMP heartbeat에 쓰는 스케줄러를 같이 쓴다. {@code @Scheduled} 작업은 따로 있는 taskScheduler에서 돈다 (SchedulingConfig). */
    public StompSessionRegistry(
            WebSocketSessions sessions,
            AppTime appTime,
            @Qualifier("messageBrokerTaskScheduler") TaskScheduler scheduler,
            IslandPresence presence,
            SimpUserRegistry userRegistry) {
        this.sessions = sessions;
        this.appTime = appTime;
        this.scheduler = scheduler;
        this.presence = presence;
        this.userRegistry = userRegistry;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startExpiryCheck() {
        scheduler.scheduleAtFixedRate(this::closeExpiredSessions, EXPIRY_CHECK_INTERVAL);
    }

    /** CONNECT 검사를 통과해 CONNECTED를 돌려줄 때 불린다. */
    @EventListener
    public void onConnected(SessionConnectedEvent event) {
        if (!(event.getUser() instanceof StompPrincipal principal)) {
            return;
        }
        String sessionId =
                SimpMessageHeaderAccessor.getSessionId(event.getMessage().getHeaders());
        Long userId = principal.user().userId();
        CurrentSession[] previous = {null};
        // 퇴장 대기 취소를 매핑 교체와 한 번에 한다. 따로 하면 그 사이에 옛 연결의 끊김 처리가 끼어들어 다시 붙은 사람의 퇴장 대기를 걸 수 있다.
        current.compute(userId, (id, mapped) -> {
            previous[0] = mapped;
            // 5초 안에 다시 붙었으면 퇴장시키지 않는다. 입장 알림은 섬 입장 메시지를 받을 때 정한다.
            presence.cancelLeaveTimer(userId);
            return new CurrentSession(sessionId, principal.expiresAt(), appTime.now());
        });
        if (previous[0] != null && !previous[0].sessionId().equals(sessionId)) {
            sessions.close(previous[0].sessionId(), WsCloseReason.REPLACED);
        }
    }

    /** 프론트의 DISCONNECT, 네트워크 끊김, 서버가 닫은 경우 모두 불린다. */
    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        if (!(event.getUser() instanceof StompPrincipal principal)) {
            return; // CONNECT 검사에서 거부된 연결
        }
        String sessionId = event.getSessionId();
        Long userId = principal.user().userId();
        // 지금 매핑된 연결이 끊겼을 때만 지우고 퇴장 대기를 시작한다. 밀려난 연결이나 서버가 일부러 끊은 연결(매핑을 먼저 지움)은 아무것도 하지
        // 않는다. 매핑 제거와 퇴장 대기를 한 번에 해서 그 사이에 새 연결이 끼어들지 못하게 한다.
        current.computeIfPresent(userId, (id, mapped) -> {
            if (!mapped.sessionId().equals(sessionId)) {
                return mapped;
            }
            presence.startLeaveTimer(userId);
            return null;
        });
    }

    /**
     * 그 사용자의 연결을 사유 코드로 닫고, 섬에 들어가 있었으면 바로 퇴장시킨다 (5초 퇴장 대기 없음).
     *
     * <p>매핑을 먼저 지우고 닫는다. 그래서 뒤따르는 끊김 처리는 "이미 정리된 연결"로 보고 아무것도 하지 않는다 (서버가 일부러 끊은 경우는 퇴장
     * 대기 없이 바로 퇴장).
     */
    public void disconnect(Long userId, WsCloseReason reason) {
        CurrentSession[] removed = {null};
        current.compute(userId, (id, mapped) -> {
            removed[0] = mapped;
            // 연결이 이미 끊겨 퇴장 대기 중이어도 바로 퇴장시킨다 (예: 끊긴 사이에 계정이 정지됨).
            presence.leaveNow(userId);
            return null;
        });
        if (removed[0] != null) {
            sessions.close(removed[0].sessionId(), reason);
        }
    }

    /**
     * 그 섬에 대한 접근이 없어졌다 (섬에서 나감·내보내짐·섬 삭제). 그 섬에 들어가 있거나 그 섬 채널을 구독 중이면 연결을
     * {@code ISLAND_ACCESS_REVOKED}(4006)로 닫고 바로 퇴장시킨다 (specs/island.md 나가기·내보내기). close reason에 섬 번호를 붙여
     * ({@code ISLAND_ACCESS_REVOKED:42}) 프론트가 그 섬 채널 구독만 지우게 한다.
     *
     * <ul>
     *   <li>섬 채널 구독도 보는 이유: 다른 섬에 들어가 있으면서 이 섬 채널을 구독 중일 수 있다(입장 전 구독, 화면 전환 중). Spring 기본 브로커는
     *       서버가 남의 구독을 취소할 수 없어서, 닫지 않으면 그 섬 메시지를 계속 받는다.
     *   <li>연결이 끊겨 퇴장 대기 중인데 그 섬에 있었으면 닫을 연결은 없고 바로 퇴장시킨다.
     *   <li>둘 다 아니면 아무것도 하지 않는다. 다른 섬에 있는 연결은 그대로 둔다.
     * </ul>
     *
     * <p>확인과 끊기를 매핑 잠금 안에서 해서, 그 사이에 다시 연결하거나 섬에 들어오는 처리가 끼어들지 못하게 한다.
     *
     * @return 닫았거나 퇴장시켰으면 true. false면 부르는 쪽이 알림으로 알린다
     */
    public boolean revokeIslandAccess(Long userId, Long islandId) {
        CurrentSession[] closing = {null};
        boolean[] revoked = {false};
        current.compute(userId, (id, mapped) -> {
            boolean subscribed = mapped != null && subscribesIsland(userId, mapped.sessionId(), islandId);
            if (!subscribed && !presence.isIn(userId, islandId)) {
                return mapped;
            }
            revoked[0] = true;
            // 연결을 닫으므로 다른 섬에 들어가 있었어도 그 섬에서 바로 퇴장시킨다 (서버가 일부러 끊은 경우와 같음).
            presence.leaveNow(userId);
            closing[0] = mapped;
            return null;
        });
        if (closing[0] != null) {
            sessions.close(closing[0].sessionId(), WsCloseReason.ISLAND_ACCESS_REVOKED, islandId);
        }
        return revoked[0];
    }

    /**
     * 섬 채널 구독을 받은 직후 다시 확인해 보니 그 섬 멤버가 아니다 ({@link IslandSubscribeRecheck}). 그 연결을
     * {@code ISLAND_ACCESS_REVOKED}(4006)로 닫고, 지금 연결이면 바로 퇴장시킨다. close reason에 그 섬 번호를 붙인다.
     */
    void revokeSession(Long userId, String sessionId, Long islandId) {
        current.computeIfPresent(userId, (id, mapped) -> {
            if (!mapped.sessionId().equals(sessionId)) {
                return mapped;
            }
            presence.leaveNow(userId);
            return null;
        });
        sessions.close(sessionId, WsCloseReason.ISLAND_ACCESS_REVOKED, islandId);
    }

    /**
     * 그 연결이 그 섬 채널({@code /topic/island/{islandId}/...})을 하나라도 구독 중인지. 구독은 인터셉터의 멤버 확인을 통과한 뒤에
     * 여기에 올라온다.
     */
    private boolean subscribesIsland(Long userId, String sessionId, Long islandId) {
        SimpUser user = userRegistry.getUser(String.valueOf(userId));
        SimpSession session = user == null ? null : user.getSession(sessionId);
        if (session == null) {
            return false;
        }
        String prefix = "/topic/island/" + islandId + "/";
        return session.getSubscriptions().stream()
                .anyMatch(subscription -> subscription.getDestination().startsWith(prefix));
    }

    /**
     * 그 연결이 지금 매핑된 연결일 때만 섬에 넣는다. 아니면 아무것도 하지 않는다.
     *
     * <p>입장은 멤버 확인(DB)과 섬에 넣기 사이에 틈이 있다. 그 틈에 섬에서 내보내져 {@link #disconnect}가 먼저 실행되면, 확인을 통과한
     * 입장이 뒤늦게 다시 넣고, 매핑이 없어 끊김 처리도 퇴장 대기를 걸지 않아 유령으로 남는다. 매핑 확인과 넣기를 {@link #disconnect}와 같은
     * 잠금 안에서 해서, 끊기 전이면 넣은 뒤 끊기가 지우고 끊은 뒤면 넣지 않는다.
     *
     * @param avatar 들어오는 사람의 캐릭터와 펫 (입장 스냅샷과 JOIN에 넣음)
     * @return 들어간 섬의 접속자. 매핑된 연결이 아니면(이미 끊겼거나 밀려남) 빈 값
     */
    public Optional<List<PresentUser>> enterIfCurrent(Long userId, String sessionId, Long islandId, AvatarLook avatar) {
        AtomicReference<List<PresentUser>> entered = new AtomicReference<>();
        current.computeIfPresent(userId, (id, mapped) -> {
            if (mapped.sessionId().equals(sessionId)) {
                entered.set(presence.enter(userId, islandId, avatar));
            }
            return mapped;
        });
        return Optional.ofNullable(entered.get());
    }

    /**
     * 사용자가 섬 화면을 떠났다. 지금 연결에서 온 것일 때만 바로 퇴장시키고, 연결은 그대로 둔다. 다른 탭에 밀려난 연결이 보낸 퇴장이 늦게
     * 처리되어, 새 탭에서 막 들어온 섬에서 내보내는 일이 없게 한다.
     */
    public void leaveIfCurrent(Long userId, String sessionId) {
        current.computeIfPresent(userId, (id, mapped) -> {
            if (mapped.sessionId().equals(sessionId)) {
                presence.leave(userId);
            }
            return mapped;
        });
    }

    /**
     * 만료된 연결을 닫는다. 매핑은 여기서 지우지 않고 끊김 처리({@link #onDisconnect})에 맡긴다. 재발급 뒤 곧 다시 붙는 연결이라
     * 일반 끊김처럼 다뤄야 섬 퇴장·입장 알림이 깜빡이지 않는다.
     *
     * <p>이미 닫힌 연결이 매핑에 남아 있으면 지우고 퇴장 대기를 시작한다. 연결 직후 끊기면 끊김 처리가 CONNECTED 처리보다 먼저 돌 수 있는데(다른
     * 스레드), 그러면 끊김 처리는 매핑이 없어 아무것도 하지 않고 CONNECTED 처리가 죽은 연결을 매핑한다. 그대로 두면 앞 연결로 섬에 있던 사람이
     * 퇴장하지 않고 남는다 (다른 사람 화면에 서 있는 아바타).
     */
    void closeExpiredSessions() {
        Instant now = appTime.now();
        current.forEach((userId, session) -> {
            if (!sessions.isOpen(session.sessionId())) {
                current.computeIfPresent(userId, (id, mapped) -> {
                    if (!mapped.sessionId().equals(session.sessionId())) {
                        return mapped; // 그 사이 새 연결로 바뀜
                    }
                    presence.startLeaveTimer(userId);
                    return null;
                });
            } else if (!now.isBefore(session.expiresAt())) {
                sessions.close(session.sessionId(), WsCloseReason.TOKEN_EXPIRED);
            }
        });
    }

    /**
     * 지금 매핑된 연결 모두. 관리자 "현재 접속자"에 쓴다 (specs/admin.md).
     *
     * <p>사용자마다 매핑 잠금 없이 읽은 복사본이라, 읽는 사이에 붙고 끊긴 연결은 반영되지 않을 수 있다. 보기만 하는 목록이라 그걸로 충분하다.
     */
    public List<Connection> connections() {
        return current.entrySet().stream()
                .map(entry -> new Connection(
                        entry.getKey(),
                        entry.getValue().connectedAt(),
                        sessions.isOpen(entry.getValue().sessionId())))
                .toList();
    }

    /** 그 사용자의 연결이 매핑에 있는지 (닫혔지만 1분 만료 확인 전이라 남은 연결 포함). */
    public boolean isMapped(Long userId) {
        return current.containsKey(userId);
    }

    /**
     * 매핑된 연결 하나.
     *
     * @param connectedAt 연결한 시각 (CONNECTED를 돌려줄 때)
     * @param open 연결이 실제로 열려 있는지. 연결 직후 끊긴 연결은 1분 만료 확인이 지울 때까지 매핑에 남지만 false다
     */
    public record Connection(Long userId, Instant connectedAt, boolean open) {}

    /**
     * @param sessionId 연결 id
     * @param expiresAt 이 연결을 연 Access Token의 만료 시각
     * @param connectedAt 연결한 시각
     */
    record CurrentSession(String sessionId, Instant expiresAt, Instant connectedAt) {}
}
