package com.haruisland.shop.client;

import java.time.Instant;

/** 토스 승인·조회의 결과. 승인됨, 거절됨, 결과를 모름 셋 중 하나다. */
public sealed interface TossResult {

    /** 결제가 승인됨 (토스 상태 DONE). */
    record Approved(String paymentKey, String orderId, long totalAmount, Instant approvedAt) implements TossResult {}

    /** 토스가 승인하지 않음 (카드 한도, 사용자가 결제를 끝내지 않음 등). {@code message}는 사용자에게 보여 줄 수 있는 토스 문구. */
    record Rejected(String code, String message) implements TossResult {}

    /** 시간 초과·토스 서버 오류 등으로 결과를 모름. 결제 조회로 실제 상태를 확인해야 한다. */
    record Unknown(String reason) implements TossResult {}
}
