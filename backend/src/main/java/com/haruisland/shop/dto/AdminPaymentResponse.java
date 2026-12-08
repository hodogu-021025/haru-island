package com.haruisland.shop.dto;

import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.PaymentStatus;
import java.time.Instant;

/**
 * 관리자 결제 목록 한 줄. 결제 키(paymentKey)는 비밀 키와 함께 취소를 부를 수 있는 값이라 주지 않는다 (토스 개발자센터에서는 주문 번호로 찾는다).
 *
 * @param id 결제 id. 환불({@code POST /api/admin/payments/{id}/refund})에 쓴다
 * @param nickname 회원 이름 ({@code User.displayName()}, 회원이 없으면 null)
 * @param status {@code REFUNDING}이면 토스 결과를 몰라 "환불 확인 필요"이고, 환불을 다시 누르면 이어서 처리한다
 */
public record AdminPaymentResponse(
        Long id,
        String orderId,
        Long userId,
        String nickname,
        String packageName,
        long amount,
        long currencyAmount,
        PaymentStatus status,
        Instant approvedAt,
        Instant canceledAt,
        Instant createdAt) {

    public static AdminPaymentResponse of(Payment payment, String nickname, String packageName) {
        return new AdminPaymentResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getUserId(),
                nickname,
                packageName,
                payment.getAmount(),
                payment.getCurrencyAmount(),
                payment.getStatus(),
                payment.getApprovedAt(),
                payment.getCanceledAt(),
                payment.getCreatedAt());
    }
}
