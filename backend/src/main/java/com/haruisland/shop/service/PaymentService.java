package com.haruisland.shop.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.shop.client.TossPaymentsClient;
import com.haruisland.shop.client.TossResult;
import com.haruisland.shop.domain.CurrencyPackage;
import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.PaymentStatus;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.dto.ChargeResponse;
import com.haruisland.shop.dto.ConfirmPaymentRequest;
import com.haruisland.shop.dto.OrderResponse;
import com.haruisland.shop.dto.PaymentListResponse;
import com.haruisland.shop.dto.PaymentResponse;
import com.haruisland.shop.repository.CurrencyPackageRepository;
import com.haruisland.shop.repository.PaymentRepository;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 재화 충전: 주문 만들기 → (프론트가 토스 결제창) → 승인과 재화 지급 (specs/shop.md "재화 충전"). */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    /** 내 결제 내역에 보여 줄 상태. 결제창만 열고 끝낸 READY 주문은 빼고 보여 준다. */
    private static final EnumSet<PaymentStatus> HISTORY_STATUSES =
            EnumSet.of(PaymentStatus.DONE, PaymentStatus.FAILED, PaymentStatus.REFUNDING, PaymentStatus.CANCELED);

    private final CurrencyPackageRepository currencyPackageRepository;
    private final PaymentRepository paymentRepository;
    private final TossPaymentsClient tossPaymentsClient;
    private final ChargeRecorder chargeRecorder;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;

    /**
     * 판매 중인 패키지로 READY 주문을 만든다. 금액과 재화 수량은 패키지 값을 복사한다.
     *
     * <p>부를 때마다 주문이 하나씩 생기므로 사용자별 호출 횟수를 제한한다 ({@code app.rate-limit.payment-order}, 넘으면 429).
     */
    @Transactional
    public OrderResponse createOrder(Long userId, Long packageId) {
        rateLimiter.checkUser("payment-order", userId, rateLimits.paymentOrder());
        CurrencyPackage currencyPackage = currencyPackageRepository
                .findByIdAndOnSaleTrue(packageId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        Payment payment = paymentRepository.save(Payment.ready(newOrderId(), userId, currencyPackage));
        return OrderResponse.of(payment, currencyPackage.getName());
    }

    /**
     * 결제를 승인하고 재화를 넣는다. 이 메서드에는 트랜잭션이 없다: 토스 응답을 기다리는 동안 DB 연결과 지갑 잠금을 붙잡지 않기 위해서다.
     *
     * <ol>
     *   <li>내 READY 주문인지, 금액이 주문 금액과 같은지 확인 (다르면 토스를 부르지 않음)
     *   <li>토스 승인. 결과를 모르면(시간 초과 등) 토스 결제 조회로 실제 상태를 확인
     *   <li>승인됨 → {@link ChargeRecorder#approve} (READY일 때만 DONE, 재화 지급). 거절됨 → 주문 FAILED
     * </ol>
     */
    public ChargeResponse confirm(Long userId, ConfirmPaymentRequest request) {
        // 남의 주문은 없는 주문과 똑같이 404로 답한다 (주문 번호가 있는지 알려 주지 않음).
        Payment payment = paymentRepository
                .findByOrderIdAndUserId(request.orderId(), userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        if (payment.getStatus() != PaymentStatus.READY) {
            throw new BusinessException(ShopErrorCode.PAYMENT_ALREADY_PROCESSED);
        }
        if (request.amount() != payment.getAmount()) {
            throw new BusinessException(ShopErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }

        TossResult result = tossPaymentsClient.confirm(request.paymentKey(), payment.getOrderId(), payment.getAmount());
        if (result instanceof TossResult.Unknown) {
            result = tossPaymentsClient.lookup(request.paymentKey(), payment.getOrderId());
        }

        return switch (result) {
            case TossResult.Approved approved -> {
                // 토스가 승인한 결제가 이 주문과 다르면 재화를 넣지 않는다 (다른 주문의 결제 키를 보낸 경우 등).
                if (!payment.getOrderId().equals(approved.orderId()) || approved.totalAmount() != payment.getAmount()) {
                    log.error(
                            "토스 승인 결과가 주문과 다름: paymentId={}, tossOrderId={}, tossAmount={}",
                            payment.getId(),
                            approved.orderId(),
                            approved.totalAmount());
                    throw new BusinessException(ShopErrorCode.PAYMENT_CONFIRM_FAILED);
                }
                yield approveOrRetry(payment, approved);
            }
            case TossResult.Rejected rejected -> {
                chargeRecorder.fail(payment.getId());
                throw new BusinessException(ShopErrorCode.PAYMENT_CONFIRM_FAILED, rejected.message());
            }
            // 조회로도 결과를 모르면 주문을 READY로 둔다. 같은 값으로 다시 승인을 요청하면 이어서 처리된다 (토스 Idempotency-Key).
            case TossResult.Unknown unknown -> {
                // 토스가 실제로는 승인했을 수 있다. 회원이 다시 시도하지 않으면(창을 닫음, 탈퇴) 돈은 나갔는데 주문이 READY로 남으므로,
                // 관리자가 찾을 수 있게 주문 번호와 함께 ERROR로 남긴다.
                log.error("토스 승인 결과를 확인하지 못해 주문을 READY로 둠: paymentId={}", payment.getId());
                throw new BusinessException(ShopErrorCode.PAYMENT_CONFIRM_FAILED, "결제 결과를 확인하지 못했습니다. 잠시 후 다시 시도해 주세요");
            }
        };
    }

    /**
     * 토스가 승인한 결제를 반영한다. 반영이 업무 규칙이 아닌 이유(DB 연결 끊김, 시간 초과 등)로 실패하면 트랜잭션이 롤백되어 주문은 READY로 남고, 돈은 나갔는데
     * 재화가 없는 상태가 된다. 이때 500 대신 "다시 시도" 502로 답한다: 같은 값으로 다시 승인을 요청하면 토스가 같은 승인 결과를 돌려주어 이어서 처리된다
     * (Idempotency-Key). 관리자가 찾을 수 있게 주문 번호와 함께 ERROR로 남긴다.
     */
    private ChargeResponse approveOrRetry(Payment payment, TossResult.Approved approved) {
        try {
            return chargeRecorder
                    .approve(payment.getId(), approved.paymentKey(), approved.approvedAt())
                    .orElseThrow(() -> new BusinessException(
                            ShopErrorCode.PAYMENT_CONFIRM_FAILED, "결제 승인 중 회원 탈퇴가 처리됐습니다. 결제 취소 확인이 필요합니다"));
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error(
                    "토스 승인 뒤 반영하지 못함 (주문 READY, 다시 승인하면 이어서 처리됨): paymentId={}, orderId={}",
                    payment.getId(),
                    payment.getOrderId(),
                    e);
            throw new BusinessException(ShopErrorCode.PAYMENT_CONFIRM_FAILED, "결제 결과를 반영하지 못했습니다. 잠시 후 다시 시도해 주세요");
        }
    }

    /** 내 결제 내역 (최근 50개, 최신순). 결제창만 열고 끝낸 주문(READY)은 뺀다. */
    @Transactional(readOnly = true)
    public PaymentListResponse listMine(Long userId) {
        List<Payment> payments = paymentRepository.findTop50ByUserIdAndStatusInOrderByIdDesc(userId, HISTORY_STATUSES);
        Map<Long, String> packageNames =
                currencyPackageRepository
                        .findAllById(
                                payments.stream().map(Payment::getPackageId).collect(Collectors.toSet()))
                        .stream()
                        .collect(Collectors.toMap(CurrencyPackage::getId, CurrencyPackage::getName, (a, b) -> a));
        return new PaymentListResponse(payments.stream()
                .map(payment -> PaymentResponse.of(payment, packageNames.get(payment.getPackageId())))
                .toList());
    }

    /** 추측할 수 없는 주문 번호. 토스 규칙(영문·숫자·-·_ 6~64자)에 맞춘다. */
    private static String newOrderId() {
        return "haru_" + UUID.randomUUID().toString().replace("-", "");
    }
}
