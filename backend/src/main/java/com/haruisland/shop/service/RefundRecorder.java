package com.haruisland.shop.service;

import com.haruisland.admin.AdminFacade;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.PaymentStatus;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.domain.Wallet;
import com.haruisland.shop.repository.CurrencyLedgerRepository;
import com.haruisland.shop.repository.PaymentRepository;
import com.haruisland.shop.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 환불의 DB 쪽 (specs/shop.md "환불과 관리자 지급"). 토스 취소는 {@link RefundService}가 트랜잭션 밖에서 하고, 그 앞뒤의 짧은 트랜잭션만
 * 여기서 한다 (토스 응답을 기다리는 동안 DB 연결과 지갑 잠금을 붙잡지 않기 위해서다).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundRecorder {

    private final PaymentRepository paymentRepository;
    private final WalletRepository walletRepository;
    private final CurrencyLedgerRepository currencyLedgerRepository;
    private final AdminFacade adminFacade;
    private final AppTime appTime;

    /**
     * 환불을 시작한다. 한 트랜잭션에서: 주문 행 잠금 → 지갑 행 잠금 → 재화 회수(REFUND 내역) → 주문 REFUNDING → 조치 이력(REFUND).
     *
     * <p>이미 REFUNDING이면(앞선 환불의 토스 결과를 모름) 아무것도 바꾸지 않고, 부르는 쪽은 토스 취소부터 이어서 한다. 이때는 조치 이력도 새로 남기지
     * 않는다 (같은 환불을 두 번으로 세지 않게).
     *
     * @throws BusinessException 없는 결제면 {@code 404 NOT_FOUND}. 승인 전·이미 환불한 결제, 탈퇴해 지갑이 없는 회원, 충전한 재화를 이미 써서
     *     잔액이 모자라면 {@code 409 REFUND_NOT_ALLOWED}
     */
    @Transactional
    public void start(Long adminId, Long paymentId, String reason) {
        Payment payment = paymentRepository
                .findByIdForUpdate(paymentId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        PaymentStatus status = payment.getStatus();
        if (status == PaymentStatus.REFUNDING) {
            return;
        }
        if (status == PaymentStatus.CANCELED) {
            throw new BusinessException(ShopErrorCode.REFUND_NOT_ALLOWED, "이미 환불한 결제입니다");
        }
        if (status != PaymentStatus.DONE) {
            throw new BusinessException(ShopErrorCode.REFUND_NOT_ALLOWED, "승인되지 않은 결제는 환불할 수 없습니다");
        }
        Wallet wallet = walletRepository
                .findByUserIdForUpdate(payment.getUserId())
                .orElseThrow(() -> new BusinessException(ShopErrorCode.REFUND_NOT_ALLOWED, "탈퇴한 회원의 결제는 환불할 수 없습니다"));
        if (!wallet.canAfford(payment.getCurrencyAmount())) {
            throw new BusinessException(ShopErrorCode.REFUND_NOT_ALLOWED, "충전한 재화를 이미 써서 환불할 수 없습니다");
        }
        wallet.spend(payment.getCurrencyAmount());
        currencyLedgerRepository.save(CurrencyLedger.refund(payment));
        // 주문 행을 잠근 채 DONE을 확인했으므로 반드시 1행이 바뀐다. 아니면 회수를 롤백한다 (재화를 두 번 회수하지 않게).
        if (paymentRepository.markRefundingIfDone(paymentId, appTime.now()) != 1) {
            throw new IllegalStateException("환불을 시작하지 못함: paymentId=" + paymentId);
        }
        adminFacade.recordAction(adminId, AdminActionType.REFUND, AdminTargetType.PAYMENT, paymentId, reason);
    }

    /** 토스가 취소한 주문을 CANCELED로 남긴다 (REFUNDING일 때만). 다른 요청이 먼저 반영했으면 아무것도 하지 않는다. */
    @Transactional
    public void complete(Long paymentId) {
        if (paymentRepository.markCanceledIfRefunding(paymentId, appTime.now()) == 1) {
            log.info("환불 완료 (토스 결제 취소): paymentId={}", paymentId);
        }
    }

    /**
     * 토스가 취소를 거절한 주문을 DONE으로 되돌리고 회수한 재화를 돌려준다(REFUND_ROLLBACK 내역). 주문을 되돌린 요청만 재화를 돌려준다.
     *
     * <p>그사이 회원이 탈퇴해 지갑이 없으면 재화는 돌려주지 않고 주문만 DONE으로 돌린다.
     */
    @Transactional
    public void rollback(Long paymentId) {
        if (paymentRepository.markDoneIfRefunding(paymentId, appTime.now()) == 0) {
            return;
        }
        log.info("토스가 취소를 거절해 환불을 되돌림: paymentId={}", paymentId);
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        walletRepository
                .findByUserIdForUpdate(payment.getUserId())
                .ifPresentOrElse(
                        wallet -> {
                            wallet.charge(payment.getCurrencyAmount());
                            currencyLedgerRepository.save(CurrencyLedger.refundRollback(payment));
                        },
                        () -> log.warn("환불을 되돌렸지만 회원이 탈퇴해 재화는 돌려주지 않음: paymentId={}", paymentId));
    }
}
