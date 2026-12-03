package com.haruisland.common.security;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

/**
 * 보안 필터가 쓰는 에러 코드.
 *
 * <p>지금은 "로그인하지 않은 요청" 하나만 있다. 만료·재발급 같은 나머지 401 코드는 로그인 기능에서 JWT 필터를 붙일 때 추가한다.
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum SecurityErrorCode implements ErrorCode {
    ACCESS_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다");

    private final HttpStatus status;
    private final String message;
}
