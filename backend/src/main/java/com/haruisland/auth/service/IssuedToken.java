package com.haruisland.auth.service;

import java.time.Instant;

/**
 * 발급한 토큰과 만료 시각.
 *
 * @param value 서명한 JWT 문자열
 */
public record IssuedToken(String value, Instant expiresAt) {

    /** 실수로 로그에 찍혀도 토큰이 남지 않게 가린다. */
    @Override
    public String toString() {
        return "IssuedToken[value=****, expiresAt=" + expiresAt + "]";
    }
}
