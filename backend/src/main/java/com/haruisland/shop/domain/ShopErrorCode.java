package com.haruisland.shop.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

/** 상점·결제 에러 코드 (specs/errors.md). */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum ShopErrorCode implements ErrorCode {
    INSUFFICIENT_BALANCE(HttpStatus.CONFLICT, "재화가 부족합니다"),
    ITEM_ALREADY_OWNED(HttpStatus.CONFLICT, "이미 가진 아이템입니다"),
    /** 그 종류를 모두 가져서 더 뽑을 것이 없음. */
    DRAW_COMPLETED(HttpStatus.CONFLICT, "이미 모두 모았어요"),
    PAYMENT_AMOUNT_MISMATCH(HttpStatus.BAD_REQUEST, "결제 금액이 주문 금액과 다릅니다"),
    PAYMENT_ALREADY_PROCESSED(HttpStatus.CONFLICT, "이미 처리된 결제입니다"),
    PAYMENT_CONFIRM_FAILED(HttpStatus.BAD_GATEWAY, "결제를 승인하지 못했습니다"),
    REFUND_NOT_ALLOWED(HttpStatus.CONFLICT, "환불할 수 없는 결제입니다");

    private final HttpStatus status;
    private final String message;
}
