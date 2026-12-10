package com.haruisland.auth.service;

import com.haruisland.auth.MemberSuspendedEvent;
import com.haruisland.auth.MemberUnsuspendedEvent;
import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.auth.repository.SuspensionMarkStore;
import com.haruisland.auth.service.SuspensionService.ActiveSuspension;
import com.haruisland.common.time.AppTime;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.world.WorldFacade;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 정지·정지 해제가 커밋된 뒤의 처리 (specs/admin.md "정지" 표, CONVENTIONS.md "커밋 뒤에 실행할 일").
 *
 * <ul>
 *   <li>정지: Redis 정지 표시 쓰기 → Refresh Token 삭제 → 접속 중이면 close 4007 {@code ACCOUNT_SUSPENDED}. 표시를 먼저 써서, 연결이
 *       닫히자마자 남은 Access Token으로 다시 CONNECT해도 거부되게 한다.
 *   <li>해제: Redis 정지 표시 지우기.
 * </ul>
 *
 * <p>Redis 표시는 이벤트의 값이 아니라 DB를 다시 읽어 맞춘다 ({@link SuspensionService#currentSuspension}). 그래서 정지·해제가 겹쳐 처리 순서가
 * 뒤바뀌어도 마지막에 커밋된 상태를 따른다.
 *
 * <p>실패하면 로그를 남기고 한 번 다시 시도한다. 그래도 실패하면 DB가 기준이라 피해는 최대 30분(Access Token 수명)이다: 로그인·재발급은 DB의
 * 정지 상태를 본다. 예외는 밖으로 던지지 않는다 (이미 커밋된 정지·해제를 부른 쪽이 실패로 알지 않게).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SuspensionListener {

    private static final int ATTEMPTS = 2;

    private final SuspensionService suspensionService;
    private final SuspensionMarkStore suspensionMarkStore;
    private final RefreshTokenStore refreshTokenStore;
    private final WorldFacade worldFacade;
    private final AppTime appTime;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSuspended(MemberSuspendedEvent event) {
        Long userId = event.userId();
        // 그사이 해제가 커밋됐으면 로그인 기록과 연결은 그대로 둔다. DB를 다시 읽지 못했으면 이벤트대로 이어서 막는다.
        boolean lifted = attempt("정지 표시", userId, () -> syncMark(userId))
                .map(suspended -> !suspended)
                .orElse(false);
        if (lifted) {
            return;
        }
        attempt("로그인 기록 삭제", userId, () -> {
            refreshTokenStore.delete(userId);
            return true;
        });
        disconnectQuietly(userId);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUnsuspended(MemberUnsuspendedEvent event) {
        attempt("정지 표시 지우기", event.userId(), () -> syncMark(event.userId()));
    }

    /** DB의 지금 정지 상태대로 Redis 표시를 쓰거나 지운다. 지금 정지 중이면 true. */
    private boolean syncMark(Long userId) {
        Optional<ActiveSuspension> current = suspensionService.currentSuspension(userId);
        current.ifPresentOrElse(
                suspension -> suspensionMarkStore.mark(userId, suspension.until(), appTime.now()),
                () -> suspensionMarkStore.clear(userId));
        return current.isPresent();
    }

    /** 실패하면 한 번 다시 시도한다. 두 번 모두 실패하면 로그를 남기고 비어 있는 값. */
    private <T> Optional<T> attempt(String what, Long userId, Supplier<T> action) {
        for (int tried = 1; ; tried++) {
            try {
                return Optional.of(action.get());
            } catch (RuntimeException e) {
                if (tried >= ATTEMPTS) {
                    log.error("{} 실패, DB 기준으로 최대 30분 뒤 반영됨: userId={}", what, userId, e);
                    return Optional.empty();
                }
                log.warn("{} 실패, 한 번 다시 시도: userId={}, cause={}", what, userId, e.toString());
            }
        }
    }

    /** 끊기가 실패해도 정지는 그대로다. 남은 연결은 Access Token이 만료되면 world가 닫는다. */
    private void disconnectQuietly(Long userId) {
        try {
            worldFacade.disconnect(userId, WsCloseReason.ACCOUNT_SUSPENDED);
        } catch (RuntimeException e) {
            log.warn("정지된 회원의 실시간 연결을 끊지 못함: userId={}", userId, e);
        }
    }
}
