package com.haruisland.common.websocket;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.web.socket.CloseStatus;

/**
 * 서버가 WebSocket 연결을 끊거나 CONNECT를 거부하는 사유 (specs/world.md의 연결 종료 사유 코드 표).
 *
 * <p>프론트는 사유마다 다르게 행동한다 (재발급 후 재연결, 로그인 화면, 재연결 안 함). 그래서 한 번 정한 이름과 번호는 바꾸지 않는다.
 *
 * <ul>
 *   <li>연결 중에 끊을 때는 close 프레임의 코드와 reason에 담는다 ({@link #toCloseStatus()}).
 *   <li>CONNECT를 거부할 때는 ERROR 프레임의 {@code message} 헤더에 이름을 담는다 ({@link StompErrorHandler}).
 * </ul>
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum WsCloseReason {
    TOKEN_EXPIRED(4001),
    TOKEN_INVALID(4002),
    REPLACED(4003),
    OTHER_DEVICE_LOGIN(4004),
    LOGGED_OUT(4005),
    ISLAND_ACCESS_REVOKED(4006),
    ACCOUNT_SUSPENDED(4007),
    FORCE_DISCONNECTED(4008);

    private final int code;

    public CloseStatus toCloseStatus() {
        return new CloseStatus(code, name());
    }

    /**
     * 사유 이름 뒤에 {@code :}와 대상을 붙인다. 예: {@code ISLAND_ACCESS_REVOKED:42}(어느 섬에서 빠졌는지). 프론트는 close 코드로 사유를,
     * reason의 {@code :} 뒤로 대상을 읽는다. close reason은 123바이트까지라 짧은 값만 붙인다.
     */
    public CloseStatus toCloseStatus(Object target) {
        return new CloseStatus(code, name() + ":" + target);
    }
}
