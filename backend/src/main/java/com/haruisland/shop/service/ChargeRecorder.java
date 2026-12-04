package com.haruisland.shop.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.time.AppTime;
import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.domain.Wallet;
import com.haruisland.shop.dto.ChargeResponse;
import com.haruisland.shop.repository.CurrencyLedgerRepository;
import com.haruisland.shop.repository.PaymentRepository;
import com.haruisland.shop.repository.WalletRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 토스 승인 결과를 DB에 반영한다. 토스 호출은 {@link PaymentService}가 트랜잭션 밖에서 하고, 그 결과만 여기서 짧은 트랜잭션으로 남긴다.
 * (토스 응답을 기다리는 동안 DB 연결과 지갑 잠금을 붙잡지 않기 위해서다.)
 */
@Service
@RequiredArgsConstructor
public class ChargeRecorder {

    private final PaymentRepository paymentRepository;
    private final WalletRepository walletRepository;
    private final CurrencyLedgerRepository currencyLedgerRepository;
    private final AppTime appTime;

    /**
     * 한 트랜잭션에서: 주문을 READY → DONE으로 바꾸고(READY일 때만), 바뀌었으면 지갑 잠금 → 재화 지급 → 재화 내역(CHARGE).
     *
     * @throws BusinessException PAYMENT_ALREADY_PROCESSED: 다른 요청이 먼저 처리해서 바뀐 행이 없음. 재화를 넣지 않는다.
     */
    @Transactional
    public ChargeResponse approve(Long paymentId, String paymentKey, Instant approvedAt) {
        int updated = paymentRepository.markDoneIfReady(paymentId, paymentKey, approvedAt, appTime.now());
        if (updated == 0) {
            throw new BusinessException(ShopErrorCode.PAYMENT_ALREADY_PROCESSED);
        }
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        // 가입 때 지갑이 함께 만들어지므로 없으면 데이터가 잘못된 것이다. 이때는 주문 상태도 함께 롤백되어 READY로 남는다.
        Wallet wallet = walletRepository
                .findByUserIdForUpdate(payment.getUserId())
                .orElseThrow(() -> new IllegalStateException("지갑이 없는 회원: " + payment.getUserId()));
        wallet.charge(payment.getCurrencyAmount());
        currencyLedgerRepository.save(CurrencyLedger.charge(payment));
        return new ChargeResponse(payment.getOrderId(), payment.getCurrencyAmount(), wallet.getBalance());
    }

    /** 토스가 승인을 거절한 주문을 FAILED로 남긴다 (READY일 때만). 재화는 넣지 않는다. */
    @Transactional
    public void fail(Long paymentId) {
        paymentRepository.markFailedIfReady(paymentId, appTime.now());
    }
}
