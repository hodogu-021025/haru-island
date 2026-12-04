package com.haruisland.world.service;

import com.haruisland.common.websocket.StompPrincipal;
import com.haruisland.common.websocket.WebSocketSessions;
import com.haruisland.common.websocket.WsCloseReason;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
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
 * </ul>
 *
 * <p>서버 1대 기준이라 매핑을 메모리에 둔다. 서버를 여러 대로 늘리면 Redis로 옮겨야 한다.
 */
@Component
@RequiredArgsConstructor
public class StompSessionRegistry {

    private final WebSocketSessions sessions;

    private final Map<Long, CurrentSession> current = new ConcurrentHashMap<>();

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
     * @param sessionId 연결 id
     * @param expiresAt 이 연결을 연 Access Token의 만료 시각
     */
    record CurrentSession(String sessionId, Instant expiresAt) {}
}
