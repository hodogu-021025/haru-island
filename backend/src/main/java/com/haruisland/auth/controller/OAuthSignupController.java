package com.haruisland.auth.controller;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.dto.LoginResponse;
import com.haruisland.auth.dto.OAuthSignupRequest;
import com.haruisland.auth.service.GoogleSignupService;
import com.haruisland.auth.service.LoginResult;
import com.haruisland.common.error.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 구글 첫 로그인 뒤 닉네임을 받아 가입한다 (specs/auth.md "구글 가입"). 로그인 없이 부를 수 있어서 IP당 호출 횟수를 제한하고, 쿠키(가입
 * 티켓)로 본인을 알아내므로 Origin을 확인한다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth/oauth")
public class OAuthSignupController {

    private final GoogleSignupService googleSignupService;
    private final CookieOriginGuard originGuard;
    private final RefreshCookie refreshCookie;
    private final OAuthCookies oauthCookies;

    /** 가입하고 바로 로그인시킨다. 응답은 로그인과 같은 모양이고, 가입 티켓 쿠키는 지운다 (티켓이 없거나 만료된 401에서도). */
    @PostMapping("/signup")
    @IpRateLimited("oauth-signup")
    ResponseEntity<LoginResponse> signUp(
            @Valid @RequestBody OAuthSignupRequest request,
            @CookieValue(name = OAuthCookies.SIGNUP, required = false) String ticketId,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        originGuard.check(httpRequest);
        LoginResult result;
        try {
            result = googleSignupService.signUp(ticketId, request.nickname());
        } catch (BusinessException e) {
            if (e.getErrorCode() == AuthErrorCode.OAUTH_SIGNUP_EXPIRED) {
                // 에러 응답은 공통 처리기가 만든다 (CONVENTIONS 규칙 8). 쓸 수 없는 티켓 쿠키를 지우는 헤더만 먼저 실어 둔다.
                httpResponse.addHeader(
                        HttpHeaders.SET_COOKIE, oauthCookies.expiredSignup().toString());
            }
            throw e;
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(
                        HttpHeaders.SET_COOKIE,
                        refreshCookie.of(result.refreshToken()).toString())
                .header(HttpHeaders.SET_COOKIE, oauthCookies.expiredSignup().toString())
                .body(LoginResponse.of(result.accessToken()));
    }
}
