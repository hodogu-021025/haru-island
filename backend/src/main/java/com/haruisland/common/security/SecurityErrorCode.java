package com.haruisland.common.security;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

/**
 * 보안 필터가 쓰는 에러 코드. 로그인도 {@link #ACCOUNT_SUSPENDED}를 같이 쓴다 (코드 이름은 한 곳에만 둔다).
 *
 * <p>프론트는 401 중에 {@link #ACCESS_TOKEN_EXPIRED}일 때만 재발급을 시도하고, 나머지는 로그인 화면으로 보낸다 (specs/errors.md).
 * Refresh Token 쪽 코드(REFRESH_TOKEN_*)는 재발급·로그아웃만 쓰므로 {@code auth}의 {@code AuthErrorCode}에 있다.
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum SecurityErrorCode implements ErrorCode {
    ACCESS_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다"),
    ACCESS_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "로그인이 만료되었습니다"),
    ACCOUNT_SUSPENDED(HttpStatus.FORBIDDEN, "이용이 정지된 계정입니다");

    private final HttpStatus status;
    private final String message;
}
