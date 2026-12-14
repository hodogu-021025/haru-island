package com.haruisland.common.websocket;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;

/**
 * 클라이언트 메시지 처리 중 예외가 나면 ERROR 프레임의 {@code message} 헤더에 사유 코드만 담아 보낸다 (specs/world.md, specs/errors.md).
 *
 * <p>Spring은 ERROR 프레임을 보낸 뒤 연결을 닫는다. 프론트는 이 코드로 재발급할지, 로그인 화면으로 갈지, 재연결하지 않을지를 정한다.
 *
 * <p>기본 처리기는 예외 문구를 그대로 내보내므로 서버 내부 내용이 새어 나갈 수 있다. 그래서 모르는 예외는 {@code INTERNAL_ERROR}만 보내고
 * 자세한 내용은 서버 로그에만 남긴다.
 */
@Slf4j
@Component
public class StompErrorHandler extends StompSubProtocolErrorHandler {

    private static final byte[] EMPTY_PAYLOAD = new byte[0];

    @Override
    public Message<byte[]> handleClientMessageProcessingError(Message<byte[]> clientMessage, Throwable ex) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.ERROR);
        accessor.setMessage(reasonCode(ex));
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(EMPTY_PAYLOAD, accessor.getMessageHeaders());
    }

    /** 인터셉터에서 던진 예외는 Spring이 감싸서 넘기므로 안쪽까지 내려가 찾는다. */
    private static String reasonCode(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof StompConnectRejectedException rejected) {
                return rejected.reason().name();
            }
            if (t instanceof BusinessException business) {
                return business.getErrorCode().code();
            }
        }
        log.error("STOMP 메시지 처리 실패", ex);
        return CommonErrorCode.INTERNAL_ERROR.code();
    }
}
