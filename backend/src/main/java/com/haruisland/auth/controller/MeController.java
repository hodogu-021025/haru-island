package com.haruisland.auth.controller;

import com.haruisland.auth.dto.MeResponse;
import com.haruisland.auth.service.MeService;
import com.haruisland.common.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 내 정보. */
@RestController
@RequiredArgsConstructor
public class MeController {

    private final MeService meService;

    @GetMapping("/api/me")
    MeResponse me(@AuthenticationPrincipal AuthUser user) {
        return meService.me(user.userId());
    }
}
