package com.haruisland.common.websocket;

import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * STOMP CONNECT를 거부할 때 던진다. {@link StompErrorHandler}가 사유 이름을 ERROR 프레임의 {@code message} 헤더에 담는다.
 *
 * <p>예: {@code throw new StompConnectRejectedException(WsCloseReason.TOKEN_EXPIRED);}
 */
@Getter
@Accessors(fluent = true)
public class StompConnectRejectedException extends RuntimeException {

    private final WsCloseReason reason;

    public StompConnectRejectedException(WsCloseReason reason) {
        super(reason.name());
        this.reason = reason;
    }
}
