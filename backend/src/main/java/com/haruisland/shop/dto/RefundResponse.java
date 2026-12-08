package com.haruisland.shop.dto;

import com.haruisland.shop.domain.PaymentStatus;

/**
 * 환불 결과.
 *
 * @param status {@code CANCELED}면 환불 끝. {@code REFUNDING}이면 토스 결과를 몰라 "환불 확인 필요"이고, 같은 요청을 다시 보내면 이어서 처리한다
 */
public record RefundResponse(Long paymentId, PaymentStatus status) {}
