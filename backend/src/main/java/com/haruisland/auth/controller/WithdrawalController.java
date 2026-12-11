package com.haruisland.auth.controller;

import com.haruisland.auth.dto.WithdrawalPreviewResponse;
import com.haruisland.auth.dto.WithdrawalRequest;
import com.haruisland.auth.service.WithdrawalService;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 회원 탈퇴 (specs/auth.md "회원 탈퇴"). */
@RestController
@RequiredArgsConstructor
public class WithdrawalController {

    private final WithdrawalService withdrawalService;
    private final ClientIpResolver clientIpResolver;
    private final RefreshCookie refreshCookie;
    private final CookieOriginGuard originGuard;

    /** 탈퇴 경고 화면에 보여 줄 값. */
    @GetMapping("/api/me/withdrawal-preview")
    WithdrawalPreviewResponse preview(@AuthenticationPrincipal AuthUser user) {
        return withdrawalService.preview(user.userId());
    }

    /**
     * 탈퇴한다. 되돌릴 수 없어서 Access Token에 더해 본인 확인(비밀번호)을 받고, 다른 사이트가 대신 보낸 요청이 아닌지 Origin도 확인한다.
     * 성공하면 Refresh 쿠키를 지운다. 본문이 있어서 DELETE가 아니라 POST다.
     */
    @PostMapping("/api/me/withdrawal")
    ResponseEntity<Void> withdraw(
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody WithdrawalRequest request,
            HttpServletRequest httpRequest) {
        originGuard.check(httpRequest);
        withdrawalService.withdraw(user.userId(), request.password(), clientIpResolver.resolve(httpRequest));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshCookie.expired().toString())
                .build();
    }
}
