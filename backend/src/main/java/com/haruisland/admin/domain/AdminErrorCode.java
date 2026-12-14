package com.haruisland.admin.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

/** 관리자·신고·문의·공지 에러 코드 (specs/errors.md). */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum AdminErrorCode implements ErrorCode {
    ADMIN_TARGET_FORBIDDEN(HttpStatus.FORBIDDEN, "관리자 계정에는 할 수 없습니다"),
    TOO_MANY_OPEN_INQUIRIES(HttpStatus.CONFLICT, "답변을 기다리는 문의가 " + Inquiry.MAX_OPEN_PER_USER + "개 있어 더 보낼 수 없습니다"),
    TOO_MANY_PINNED_NOTICES(HttpStatus.CONFLICT, "공지는 " + Notice.MAX_PINNED + "개까지 고정할 수 있습니다");

    private final HttpStatus status;
    private final String message;
}
