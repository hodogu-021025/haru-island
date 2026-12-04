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
    ITEM_ALREADY_OWNED(HttpStatus.CONFLICT, "이미 가진 아이템입니다");

    private final HttpStatus status;
    private final String message;
}
