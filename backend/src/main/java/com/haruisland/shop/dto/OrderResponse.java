package com.haruisland.shop.dto;

import com.haruisland.shop.domain.Payment;

/**
 * 만든 충전 주문. 프론트는 이 값 그대로 토스 결제위젯을 연다.
 *
 * @param orderId 토스에 넘길 주문 번호
 * @param orderName 결제창에 보일 상품 이름 (패키지 이름)
 * @param amount 결제 금액 (원)
 * @param currencyAmount 승인되면 들어올 재화 수량
 */
public record OrderResponse(String orderId, String orderName, long amount, long currencyAmount) {

    public static OrderResponse of(Payment payment, String packageName) {
        return new OrderResponse(payment.getOrderId(), packageName, payment.getAmount(), payment.getCurrencyAmount());
    }
}
