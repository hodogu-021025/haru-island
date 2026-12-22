package com.haruisland.admin.service;

import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.world.WorldFacade;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 강제 접속 종료 이력이 커밋된 뒤에 그 회원의 실시간 연결을 close 4008 {@code FORCE_DISCONNECTED}로 끊는다 (specs/admin.md "강제 접속
 * 종료"). 이력이 롤백되면 끊지 않는다.
 *
 * <p>그사이 스스로 나갔으면 끊을 연결이 없어 아무 일도 없다. 메모리만 다루는 일이라 다시 시도하지 않고, 실패하면 로그만 남긴다 (이미 커밋된 조치를
 * 부른 쪽이 실패로 알지 않게).
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ForceDisconnectListener {

    private final WorldFacade worldFacade;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onForceDisconnected(ForceDisconnectedEvent event) {
        try {
            worldFacade.disconnect(event.userId(), WsCloseReason.FORCE_DISCONNECTED);
        } catch (RuntimeException e) {
            log.warn("강제 접속 종료를 하지 못했습니다 (userId={})", event.userId(), e);
        }
    }
}
