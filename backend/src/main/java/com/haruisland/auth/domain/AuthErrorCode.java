package com.haruisland.auth.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

/**
 * 가입·로그인 기능의 에러 코드.
 *
 * <p>JWT 필터도 던지는 코드(ACCESS_TOKEN_*, ACCOUNT_SUSPENDED)는 common이 이 기능을 알 수 없어서
 * {@link com.haruisland.common.security.SecurityErrorCode}에 있다.
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum AuthErrorCode implements ErrorCode {
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 가입된 이메일입니다"),
    DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "이미 사용 중인 닉네임입니다");

    private final HttpStatus status;
    private final String message;
}
