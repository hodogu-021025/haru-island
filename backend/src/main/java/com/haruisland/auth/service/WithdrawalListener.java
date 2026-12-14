package com.haruisland.auth.service;

import com.haruisland.auth.MemberWithdrawnEvent;
import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.auth.repository.TokenRevocationStore;
import com.haruisland.common.time.AppTime;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.world.WorldFacade;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 탈퇴가 커밋된 뒤의 강제 로그아웃 (specs/auth.md "회원 탈퇴", CONVENTIONS.md "커밋 뒤에 실행할 일").
 *
 * <p>남은 Access Token 막기 → Refresh Token 삭제 → 접속 중이면 close 4005 {@code LOGGED_OUT}. 표시를 먼저 써서, 연결이 닫히자마자 남은
 * Access Token으로 다시 CONNECT해도 거부되게 한다.
 *
 * <p><b>같은 탈퇴에서 나온 다른 이벤트의 처리보다 먼저 실행한다</b> ({@code @Order}). 섬 기능은 탈퇴하는 회원이 남의 섬에서 빠진 것도
 * {@code IslandMemberRemovedEvent}로 알리는데, 그 처리가 먼저 돌면 탈퇴한 회원의 연결이 토큰을 막기도 전에 4006(섬에서 나감)으로 닫혀서,
 * 프론트가 내 섬으로 다시 연결하려 든다. 내 섬에 들어가 있던 섬원의 연결은 그 이벤트를 실시간 기능이 따로 정리한다.
 *
 * <p>실패하면 한 번 다시 시도하고, 그래도 실패하면 로그만 남긴다. 그때도 탈퇴한 회원은 재발급을 받지 못한다 (DB를 봄).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WithdrawalListener {

    private final TokenRevocationStore tokenRevocationStore;
    private final RefreshTokenStore refreshTokenStore;
    private final WorldFacade worldFacade;
    private final AppTime appTime;

    @Order(Ordered.HIGHEST_PRECEDENCE)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onWithdrawn(MemberWithdrawnEvent event) {
        Long userId = event.userId();
        // 되돌릴 수 없는 일이라 커밋된 것을 기록으로 남긴다. 개인 정보는 이미 비워졌고, 회원 번호만 남긴다.
        log.info("회원 탈퇴: userId={}", userId);
        AfterCommitTasks.run(log, "탈퇴한 회원의 토큰 막기", userId, () -> tokenRevocationStore.revokeAll(userId, appTime.now()));
        AfterCommitTasks.run(log, "로그인 기록 삭제", userId, () -> refreshTokenStore.delete(userId));
        AfterCommitTasks.runOnce(
                log, "탈퇴한 회원의 실시간 연결 끊기", userId, () -> worldFacade.disconnect(userId, WsCloseReason.LOGGED_OUT));
    }
}
