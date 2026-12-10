package com.haruisland.common.websocket;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.handler.WebSocketHandlerDecoratorFactory;

/**
 * 열려 있는 WebSocket 연결을 기억해 두고, 서버가 사유 코드(4001~4008)로 닫을 수 있게 한다 (specs/world.md의 사유 코드 전달 방식).
 *
 * <p>Spring STOMP는 서버 쪽에서 특정 연결을 close 코드와 함께 닫는 방법을 주지 않는다. 그래서 연결이 열리고 닫힐 때 끼어들어 연결을 붙잡아
 * 둔다 ({@link WebSocketConfig}에서 등록).
 *
 * <p>연결 id는 STOMP 메시지 헤더의 sessionId와 같다 ({@code SimpMessageHeaderAccessor.getSessionId}). 누구의 연결을 닫을지는
 * 세션 규칙을 가진 world 기능이 정한다. 다른 기능은 이 클래스를 직접 쓰지 않고 {@code WorldFacade.disconnect}를 부른다.
 */
@Slf4j
@Component
public class WebSocketSessions implements WebSocketHandlerDecoratorFactory {

    private final Map<String, WebSocketSession> open = new ConcurrentHashMap<>();

    /**
     * 그 연결을 사유 코드로 닫는다. 이미 닫혔으면 아무것도 하지 않는다.
     *
     * <p>close 프레임은 연결의 마지막 프레임이라, 프론트는 앞서 받은 메시지를 모두 받은 뒤 {@code event.code}로 사유를 읽는다.
     */
    public void close(String sessionId, WsCloseReason reason) {
        close(sessionId, reason.toCloseStatus());
    }

    /** 사유에 대상을 붙여 닫는다 ({@link WsCloseReason#toCloseStatus(Object)}). 4006에 어느 섬인지 담을 때 쓴다. */
    public void close(String sessionId, WsCloseReason reason, Object target) {
        close(sessionId, reason.toCloseStatus(target));
    }

    private void close(String sessionId, CloseStatus reason) {
        WebSocketSession session = open.get(sessionId);
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            session.close(reason);
        } catch (IOException e) {
            // 이미 끊어지는 중인 연결이다. 닫힘 처리(afterConnectionClosed)는 그대로 이어진다.
            log.debug("WebSocket 연결 닫기 실패: sessionId={}, reason={}", sessionId, reason, e);
        } catch (RuntimeException e) {
            // 다른 스레드가 같은 연결로 보내는 중이면 서버(Tomcat 등)에 따라 IllegalStateException이 날 수 있다.
            // 1분마다 여러 연결을 닫는 만료 확인이 여기서 멈추지 않게 로그만 남긴다.
            log.warn("WebSocket 연결 닫기 중 예외: sessionId={}, reason={}", sessionId, reason, e);
        }
    }

    /** 그 연결이 아직 열려 있는지. 닫힘 처리가 끝났거나 모르는 연결이면 false. */
    public boolean isOpen(String sessionId) {
        WebSocketSession session = open.get(sessionId);
        return session != null && session.isOpen();
    }

    @Override
    public WebSocketHandler decorate(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                open.put(session.getId(), session);
                super.afterConnectionEstablished(session);
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus closeStatus) throws Exception {
                open.remove(session.getId());
                super.afterConnectionClosed(session, closeStatus);
            }
        };
    }
}
