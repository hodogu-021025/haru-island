package com.haruisland.shop.service;

import com.haruisland.auth.domain.UserStatus;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.time.AppTime;
import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.PaymentStatus;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.domain.Wallet;
import com.haruisland.shop.dto.ChargeResponse;
import com.haruisland.shop.repository.CurrencyLedgerRepository;
import com.haruisland.shop.repository.PaymentRepository;
import com.haruisland.shop.repository.ShopUserRepository;
import com.haruisland.shop.repository.WalletRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 토스 승인 결과를 DB에 반영한다. 토스 호출은 {@link PaymentService}가 트랜잭션 밖에서 하고, 그 결과만 여기서 짧은 트랜잭션으로 남긴다.
 * (토스 응답을 기다리는 동안 DB 연결과 지갑 잠금을 붙잡지 않기 위해서다.)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChargeRecorder {

    private final PaymentRepository paymentRepository;
    private final WalletRepository walletRepository;
    private final CurrencyLedgerRepository currencyLedgerRepository;
    private final ShopUserRepository shopUserRepository;
    private final AppTime appTime;

    /**
     * 토스가 승인한 결제를 반영한다. 한 트랜잭션에서: 주문을 DONE으로 바꾸고(READY·FAILED일 때만), 바뀌었으면 지갑 잠금 → 재화 지급 → 재화
     * 내역(CHARGE).
     *
     * @throws BusinessException PAYMENT_ALREADY_PROCESSED: 다른 요청이 먼저 처리해서 바뀐 행이 없음. 재화를 넣지 않는다.
     */
    @Transactional
    public ChargeResponse approve(Long paymentId, String paymentKey, Instant approvedAt) {
        PaymentStatus before = paymentRepository.findStatusById(paymentId).orElseThrow();
        int updated = paymentRepository.markDoneIfNotProcessed(paymentId, paymentKey, approvedAt, appTime.now());
        if (updated == 0) {
            // UPDATE 전에 읽은 before는 동시에 온 다른 요청이 커밋하기 전 값(READY)일 수 있다.
            // UPDATE가 그 요청의 행 잠금을 기다린 뒤이므로, 다시 읽으면 커밋된 상태가 보인다.
            PaymentStatus now = paymentRepository.findStatusById(paymentId).orElseThrow();
            if (now != PaymentStatus.DONE) {
                // 토스에서는 승인됐는데 주문이 환불 중·취소 상태라 반영하지 못함. 관리자가 찾아볼 수 있게 남긴다.
                log.error("토스 승인을 반영하지 못함: paymentId={}, status={}", paymentId, now);
            }
            throw new BusinessException(ShopErrorCode.PAYMENT_ALREADY_PROCESSED);
        }
        if (before == PaymentStatus.FAILED) {
            // 실패로 적었던 주문을 토스가 승인했다고 알려 줌. 일어나지 않아야 하는 경우라 원인을 찾을 수 있게 남긴다.
            log.error("실패로 적었던 주문을 토스 승인에 따라 DONE으로 바꾸고 재화를 넣음: paymentId={}", paymentId);
        }
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        // 가입 때 지갑이 함께 만들어지므로 없으면 데이터가 잘못된 것이다. 이때는 주문 상태도 함께 롤백되어 READY로 남는다.
        Wallet wallet =
                walletRepository.findByUserIdForUpdate(payment.getUserId()).orElseThrow(() -> missingWallet(payment));
        wallet.charge(payment.getCurrencyAmount());
        currencyLedgerRepository.save(CurrencyLedger.charge(payment));
        log.info("재화 충전 승인: paymentId={}, amount={}", paymentId, payment.getCurrencyAmount());
        return new ChargeResponse(payment.getOrderId(), payment.getCurrencyAmount(), wallet.getBalance());
    }

    private RuntimeException missingWallet(Payment payment) {
        if (!shopUserRepository.existsByIdAndStatus(payment.getUserId(), UserStatus.WITHDRAWN)) {
            // 토스에서는 돈이 나갔는데 재화를 넣을 곳이 없다. 토스에서 직접 취소할 수 있게 주문을 남긴다.
            log.error("토스 승인은 됐지만 지갑이 없어 재화를 넣지 못함: paymentId={}, orderId={}", payment.getId(), payment.getOrderId());
            return new IllegalStateException("지갑이 없는 회원: " + payment.getUserId());
        }
        log.error("탈퇴한 회원의 결제 승인, 토스 수동 취소 필요: orderId={}", payment.getOrderId());
        return new BusinessException(ShopErrorCode.PAYMENT_CONFIRM_FAILED, "결제 승인 중 회원 탈퇴가 처리됐습니다. 결제 취소 확인이 필요합니다");
    }

    /** 토스가 승인을 거절한 주문을 FAILED로 남긴다 (READY일 때만). 재화는 넣지 않는다. */
    @Transactional
    public void fail(Long paymentId) {
        paymentRepository.markFailedIfReady(paymentId, appTime.now());
    }
}
