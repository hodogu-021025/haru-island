package com.haruisland.shop.service;

import com.haruisland.admin.AdminFacade;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.LedgerReason;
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

    record RefundAttempt(Payment payment, long number) {}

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
    public RefundAttempt start(Long adminId, Long paymentId, String reason) {
        Payment payment = paymentRepository
                .findByIdForUpdate(paymentId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        PaymentStatus status = payment.getStatus();
        if (status == PaymentStatus.REFUNDING) {
            return new RefundAttempt(payment, rollbackCount(payment));
        }
        if (status == PaymentStatus.CANCELED) {
            throw new BusinessException(ShopErrorCode.REFUND_NOT_ALLOWED, "이미 환불한 결제입니다");
        }
        if (status == PaymentStatus.CANCEL_REQUIRED) {
            // 토스에서는 승인됐을 수 있는 결제다. "승인되지 않은 결제"라고 답하면 돈이 나가지 않은 것으로 읽힌다.
            throw new BusinessException(
                    ShopErrorCode.REFUND_NOT_ALLOWED, "재화를 지급하지 않은 결제입니다. 토스 상점관리자에서 주문 번호로 직접 취소해 주세요");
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
        return new RefundAttempt(payment, rollbackCount(payment));
    }

    /**
     * 토스가 취소한 주문을 CANCELED로 남긴다 (REFUNDING일 때만). 다른 요청이 먼저 CANCELED로 반영했으면 아무것도 하지 않는다.
     *
     * <p><b>이미 DONE으로 되돌려져 있으면 바로잡는다.</b> 같은 시도의 두 요청 중 하나가 토스의 일시적 거절로 되돌린 뒤, 다른 하나가 같은 멱등키로 보낸
     * 취소가 성공한 경우다 (토스가 실패 응답을 같은 키에 저장하지 않으면 생긴다). 그대로 두면 돈은 환불됐는데 주문은 DONE이고 재화도 회원에게 남는다.
     * 그래서 주문을 잠그고 CANCELED로 바꾼 뒤 재화를 다시 회수한다(REFUND 내역). 회원이 그사이 재화를 써서 모자라거나 탈퇴해 지갑이 없으면 회수하지
     * 못하므로 ERROR 로그로 남겨 관리자가 확인하게 한다 (토스는 이미 취소했으므로 주문은 CANCELED가 맞다).
     */
    @Transactional
    public void complete(Long paymentId) {
        if (paymentRepository.markCanceledIfRefunding(paymentId, appTime.now()) == 1) {
            log.info("환불 완료 (토스 결제 취소): paymentId={}", paymentId);
            return;
        }
        Payment payment = paymentRepository.findByIdForUpdate(paymentId).orElseThrow();
        if (paymentRepository.markCanceledIfDone(paymentId, appTime.now()) == 0) {
            return; // 이미 CANCELED (다른 요청이 마무리함)
        }
        Wallet wallet =
                walletRepository.findByUserIdForUpdate(payment.getUserId()).orElse(null);
        if (wallet == null || !wallet.canAfford(payment.getCurrencyAmount())) {
            log.error(
                    "토스 취소는 됐는데 되돌린 재화를 다시 회수하지 못함, 관리자 확인 필요: paymentId={}, userId={}, 잔액={}",
                    paymentId,
                    payment.getUserId(),
                    wallet == null ? "지갑 없음" : wallet.getBalance());
            return;
        }
        wallet.spend(payment.getCurrencyAmount());
        currencyLedgerRepository.save(CurrencyLedger.refund(payment));
        log.warn("토스 취소 뒤 되돌려진 주문을 바로잡음 (CANCELED, 재화 다시 회수): paymentId={}", paymentId);
    }

    /** 이 결제의 환불을 되돌린 횟수(REFUND_ROLLBACK 내역 수). 환불 시도 번호로 멱등키를 만들고, 되돌릴 때 같은 시도인지 확인한다. */
    private long rollbackCount(Payment payment) {
        return currencyLedgerRepository.countByUserIdAndPaymentIdAndReason(
                payment.getUserId(), payment.getId(), LedgerReason.REFUND_ROLLBACK);
    }

    /**
     * 토스가 취소를 거절한 주문을 DONE으로 되돌리고 회수한 재화를 돌려준다(REFUND_ROLLBACK 내역).
     *
     * <p>주문 행을 잠그고, 아직 REFUNDING이고 <b>되돌린 횟수가 {@code attempt} 그대로일 때만</b> 되돌린다. 같은 시도의 다른 요청이 먼저
     * 되돌렸거나, 되돌린 뒤 새로 시작한 환불(다음 시도)이 진행 중이면 건드리지 않는다. 앞 시도의 늦은 거절이 새 시도의 회수를 되돌리면, 새 시도의
     * 취소가 성공했을 때 돈과 재화를 모두 돌려주게 되기 때문이다.
     *
     * <p>그사이 회원이 탈퇴해 지갑이 없으면 재화는 돌려주지 않고 주문만 DONE으로 돌린다.
     *
     * @param attempt 이 요청이 취소를 보낼 때 쓴 시도 번호 ({@link #rollbackCount})
     * @return 이 요청이 되돌렸으면 true
     */
    @Transactional
    public boolean rollback(Long paymentId, long attempt) {
        Payment payment = paymentRepository.findByIdForUpdate(paymentId).orElseThrow();
        if (rollbackCount(payment) != attempt || paymentRepository.markDoneIfRefunding(paymentId, appTime.now()) == 0) {
            return false;
        }
        log.info("토스가 취소를 거절해 환불을 되돌림: paymentId={}, attempt={}", paymentId, attempt);
        walletRepository
                .findByUserIdForUpdate(payment.getUserId())
                .ifPresentOrElse(
                        wallet -> {
                            wallet.charge(payment.getCurrencyAmount());
                            currencyLedgerRepository.save(CurrencyLedger.refundRollback(payment));
                        },
                        () -> log.warn("환불을 되돌렸지만 회원이 탈퇴해 재화는 돌려주지 않음: paymentId={}", paymentId));
        return true;
    }
}
