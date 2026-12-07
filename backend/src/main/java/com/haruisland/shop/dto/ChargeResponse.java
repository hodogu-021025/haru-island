package com.haruisland.shop.dto;

/**
 * 충전 결과.
 *
 * @param orderId 승인한 주문 번호
 * @param currencyAmount 이번에 들어온 재화 수량
 * @param balance 충전 뒤 잔액
 */
public record ChargeResponse(String orderId, long currencyAmount, long balance) {}
