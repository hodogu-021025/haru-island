package com.haruisland.chat.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

/**
 * 채팅·신고·경고 에러 코드 (specs/errors.md).
 *
 * <p>신고·경고는 관리자 기능이지만 코드는 {@code chat}에 둔다 (specs/admin.md "코드는 맡은 사람의 패키지에 둡니다").
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum ChatErrorCode implements ErrorCode {
    ALREADY_REPORTED(HttpStatus.CONFLICT, "이미 신고했습니다");

    private final HttpStatus status;
    private final String message;
}
