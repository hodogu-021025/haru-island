package com.haruisland.world.service;

import com.haruisland.common.time.AppTime;
import com.haruisland.common.websocket.StompPrincipal;
import com.haruisland.common.websocket.WebSocketSessions;
import com.haruisland.common.websocket.WsCloseReason;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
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
 *   <li>연결이 끊기면, 지금 매핑된 연결이 끊긴 그 연결일 때만 매핑을 지운다. 이미 새 연결로 바뀌었으면(밀려난 연결) 그대로 둔다.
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

    private final Map<Long, CurrentSession> current = new ConcurrentHashMap<>();

    /** 만료 확인은 STOMP heartbeat에 쓰는 스케줄러를 같이 쓴다. 앱 전체의 @EnableScheduling을 켜지 않아도 된다. */
    public StompSessionRegistry(
            WebSocketSessions sessions,
            AppTime appTime,
            @Qualifier("messageBrokerTaskScheduler") TaskScheduler scheduler) {
        this.sessions = sessions;
        this.appTime = appTime;
        this.scheduler = scheduler;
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
        CurrentSession previous =
                current.put(principal.user().userId(), new CurrentSession(sessionId, principal.expiresAt()));
        if (previous != null && !previous.sessionId().equals(sessionId)) {
            sessions.close(previous.sessionId(), WsCloseReason.REPLACED);
        }
    }

    /** 프론트의 DISCONNECT, 네트워크 끊김, 서버가 닫은 경우 모두 불린다. */
    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        if (!(event.getUser() instanceof StompPrincipal principal)) {
            return; // CONNECT 검사에서 거부된 연결
        }
        String sessionId = event.getSessionId();
        current.computeIfPresent(
                principal.user().userId(),
                (userId, mapped) -> mapped.sessionId().equals(sessionId) ? null : mapped);
    }

    /**
     * 그 사용자의 연결을 사유 코드로 닫는다. 연결이 없으면 아무것도 하지 않는다.
     *
     * <p>매핑을 먼저 지우고 닫는다. 그래서 뒤따르는 끊김 처리는 "이미 정리된 연결"로 보고 아무것도 하지 않는다 (서버가 일부러 끊은 경우는 퇴장
     * 대기 없이 바로 퇴장).
     */
    public void disconnect(Long userId, WsCloseReason reason) {
        CurrentSession removed = current.remove(userId);
        if (removed != null) {
            sessions.close(removed.sessionId(), reason);
        }
    }

    /**
     * 만료된 연결을 닫는다. 매핑은 여기서 지우지 않고 끊김 처리({@link #onDisconnect})에 맡긴다. 재발급 뒤 곧 다시 붙는 연결이라
     * 일반 끊김처럼 다뤄야 섬 퇴장·입장 알림이 깜빡이지 않는다.
     */
    void closeExpiredSessions() {
        Instant now = appTime.now();
        current.values().stream()
                .filter(session -> !now.isBefore(session.expiresAt()))
                .forEach(session -> sessions.close(session.sessionId(), WsCloseReason.TOKEN_EXPIRED));
    }

    /**
     * @param sessionId 연결 id
     * @param expiresAt 이 연결을 연 Access Token의 만료 시각
     */
    record CurrentSession(String sessionId, Instant expiresAt) {}
}
