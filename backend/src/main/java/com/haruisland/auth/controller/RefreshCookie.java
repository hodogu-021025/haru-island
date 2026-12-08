package com.haruisland.auth.controller;

import com.haruisland.auth.service.IssuedToken;
import com.haruisland.common.security.JwtProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Refresh Token을 담는 쿠키. 로그인·재발급·로그아웃·구글 로그인이 같은 속성으로 쓰고 지우도록 한 곳에서 만든다.
 *
 * <ul>
 *   <li>{@code HttpOnly}: JS에서 읽을 수 없어 XSS로 훔칠 수 없다.
 *   <li>{@code Secure}: 항상 켠다. 운영에서 Spring은 CloudFront 뒤라 요청을 http로 보지만 브라우저와는 https다. 로컬의
 *       {@code http://localhost}는 브라우저가 예외로 받아 준다.
 *   <li>{@code SameSite=Lax}: 프론트와 API가 같은 주소라 충분하다.
 *   <li>{@code Path=/api/auth}: 재발급·로그아웃 요청에만 실린다.
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class RefreshCookie {

    static final String NAME = "refresh_token";
    static final String PATH = "/api/auth";

    private final JwtProperties jwtProperties;

    /** 로그아웃·재발급 실패 때 브라우저의 쿠키를 지운다. 속성(경로 등)이 같아야 같은 쿠키로 보고 지운다. */
    public ResponseCookie expired() {
        return base("").maxAge(0).build();
    }

    /** 수명은 Refresh Token·Redis TTL과 같다. */
    public ResponseCookie of(IssuedToken refreshToken) {
        return base(refreshToken.value())
                .maxAge(jwtProperties.refreshTokenTtl())
                .build();
    }

    private static ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path(PATH);
    }
}
