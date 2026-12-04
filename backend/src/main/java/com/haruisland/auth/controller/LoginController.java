package com.haruisland.auth.controller;

import com.haruisland.auth.dto.LoginRequest;
import com.haruisland.auth.dto.LoginResponse;
import com.haruisland.auth.service.LoginResult;
import com.haruisland.auth.service.LoginService;
import com.haruisland.common.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 이메일·비밀번호 로그인. 로그인 없이 부를 수 있어서 IP당 호출 횟수를 제한한다 (specs/rate-limit.md). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth")
public class LoginController {

    private final LoginService loginService;
    private final ClientIpResolver clientIpResolver;
    private final RefreshCookie refreshCookie;

    /** Access Token은 본문으로, Refresh Token은 HttpOnly 쿠키로 준다. */
    @PostMapping("/login")
    @IpRateLimited("login")
    ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        LoginResult result = loginService.login(request, clientIpResolver.resolve(httpRequest));
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.SET_COOKIE,
                        refreshCookie.of(result.refreshToken()).toString())
                .body(new LoginResponse(
                        result.accessToken().value(), result.accessToken().expiresAt()));
    }
}
