package com.haruisland.auth.controller;

import com.haruisland.auth.dto.AvatarRequest;
import com.haruisland.auth.dto.AvatarResponse;
import com.haruisland.auth.dto.MeResponse;
import com.haruisland.auth.service.MeService;
import com.haruisland.common.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 내 정보와 아바타. */
@RestController
@RequiredArgsConstructor
public class MeController {

    private final MeService meService;

    @GetMapping("/api/me")
    MeResponse me(@AuthenticationPrincipal AuthUser user) {
        return meService.me(user.userId());
    }

    /** 3D 섬의 내 아바타 캐릭터와 펫을 바꾼다. 두 값을 모두 덮어쓴다. */
    @PutMapping("/api/me/avatar")
    AvatarResponse changeAvatar(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody AvatarRequest request) {
        return meService.changeAvatar(user.userId(), request);
    }
}
