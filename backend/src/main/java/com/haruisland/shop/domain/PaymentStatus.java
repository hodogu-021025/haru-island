package com.haruisland.shop.domain;

/**
 * 충전 주문 상태 (specs/shop.md).
 *
 * <p>READY(주문만 만듦) → DONE(승인, 재화 지급) 또는 FAILED(토스가 거절). 환불은 DONE → REFUNDING → CANCELED이고, 토스가 취소를
 * 거절하면 REFUNDING → DONE으로 돌아간다.
 */
public enum PaymentStatus {
    READY,
    DONE,
    FAILED,
    REFUNDING,
    CANCEL_REQUIRED,
    CANCELED
}
