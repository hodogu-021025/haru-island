package com.haruisland.shop.dto;

import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.PaymentStatus;
import java.time.Instant;

/** 내 결제 내역 한 줄. */
public record PaymentResponse(
        String orderId,
        String packageName,
        long amount,
        long currencyAmount,
        PaymentStatus status,
        Instant approvedAt,
        Instant canceledAt,
        Instant createdAt) {

    public static PaymentResponse of(Payment payment, String packageName) {
        return new PaymentResponse(
                payment.getOrderId(),
                packageName,
                payment.getAmount(),
                payment.getCurrencyAmount(),
                payment.getStatus(),
                payment.getApprovedAt(),
                payment.getCanceledAt(),
                payment.getCreatedAt());
    }
}
