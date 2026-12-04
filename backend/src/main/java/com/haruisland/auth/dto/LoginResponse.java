package com.haruisland.auth.dto;

import java.time.Instant;

/**
 * 로그인 응답. Refresh Token은 본문이 아니라 HttpOnly 쿠키로 준다.
 *
 * @param accessToken 프론트가 메모리에만 두고 {@code Authorization: Bearer}로 보낸다
 * @param accessTokenExpiresAt 만료 시각 (UTC). 프론트가 만료 직전에 미리 재발급하는 데 쓴다
 */
public record LoginResponse(String accessToken, Instant accessTokenExpiresAt) {

    /** 실수로 로그에 찍혀도 토큰이 남지 않게 가린다. */
    @Override
    public String toString() {
        return "LoginResponse[accessToken=****, accessTokenExpiresAt=" + accessTokenExpiresAt + "]";
    }
}
