package com.haruisland.auth.controller;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.dto.LoginResponse;
import com.haruisland.auth.service.RefreshResult;
import com.haruisland.auth.service.TokenRefreshService;
import com.haruisland.common.error.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Access Token 재발급과 로그아웃 (specs/auth.md "재발급", "로그아웃"). 둘 다 Access Token 없이 Refresh 쿠키로 부르고(보안 설정에서 열어
 * 둠), Origin을 확인한다. 쿠키는 {@code Path=/api/auth}라 이 두 API와 로그인에만 실린다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth")
public class TokenController {

    private final TokenRefreshService tokenRefreshService;
    private final RefreshCookie refreshCookie;
    private final CookieOriginGuard originGuard;

    /**
     * 새 Access Token은 본문으로(로그인 응답과 같은 모양), Refresh Token은 쿠키로 준다.
     *
     * <p>Refresh Token이 틀리거나 재사용됐으면(401) 쿠키를 지운다. 다시 써 봐야 같은 결과라 브라우저에 남겨 두지 않는다. 정지(403)는 기한이 지나면
     * 같은 쿠키로 다시 쓸 수 있어 지우지 않는다.
     */
    @PostMapping("/refresh")
    ResponseEntity<LoginResponse> refresh(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken,
            HttpServletRequest request,
            HttpServletResponse response) {
        originGuard.check(request);
        RefreshResult result;
        try {
            result = tokenRefreshService.refresh(refreshToken);
        } catch (BusinessException e) {
            if (e.getErrorCode() == AuthErrorCode.REFRESH_TOKEN_INVALID
                    || e.getErrorCode() == AuthErrorCode.REFRESH_TOKEN_REUSED) {
                // 에러 응답은 공통 처리기가 만든다 (CONVENTIONS 규칙 8). 그 전에 쿠키 지우기만 응답 헤더에 실어 둔다. 공통 처리기는
                // 이미 실린 헤더를 지우지 않는다 (TokenRefreshApiTest가 401 응답의 Max-Age=0을 확인).
                response.addHeader(
                        HttpHeaders.SET_COOKIE, refreshCookie.expired().toString());
            }
            throw e;
        }
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.SET_COOKIE,
                        refreshCookie.of(result.refreshToken()).toString())
                .body(LoginResponse.of(result.accessToken()));
    }

    /** 결과와 상관없이 쿠키를 지우고 200. 프론트는 메모리의 Access Token도 버린다. */
    @PostMapping("/logout")
    ResponseEntity<Void> logout(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken, HttpServletRequest request) {
        originGuard.check(request);
        tokenRefreshService.logout(refreshToken);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie.expired().toString())
                .build();
    }
}
