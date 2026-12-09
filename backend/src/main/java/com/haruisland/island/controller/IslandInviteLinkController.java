package com.haruisland.island.controller;

import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.security.AuthUser;
import com.haruisland.island.dto.CreatedInviteLinkResponse;
import com.haruisland.island.dto.InviteLinkInfoResponse;
import com.haruisland.island.dto.MyIslandResponse;
import com.haruisland.island.service.IslandInviteLinkService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 초대 링크 (specs/island.md "초대 흐름", "초대 링크 주의점"). */
@RestController
@RequiredArgsConstructor
public class IslandInviteLinkController {

    private final IslandInviteLinkService linkService;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties limits;

    /** 링크를 새로 만든다 (이전 링크 폐기). 토큰 원문은 이 응답에서만 보여 준다. 섬장만. */
    @PostMapping("/api/islands/{islandId}/invite-link")
    @ResponseStatus(HttpStatus.CREATED)
    CreatedInviteLinkResponse create(@PathVariable Long islandId, @AuthenticationPrincipal AuthUser user) {
        return linkService.create(islandId, user.userId());
    }

    /** 지금 링크를 폐기한다. 섬장만. */
    @DeleteMapping("/api/islands/{islandId}/invite-link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable Long islandId, @AuthenticationPrincipal AuthUser user) {
        linkService.revoke(islandId, user.userId());
    }

    /** 링크 정보. 토큰을 하나씩 넣어 보는 것을 막으려고 IP당 호출 횟수를 제한한다. */
    @GetMapping("/api/invite-links/{token}")
    InviteLinkInfoResponse info(@PathVariable String token, HttpServletRequest request) {
        rateLimiter.checkIp("invite-link", request, limits.inviteLink());
        return linkService.info(token);
    }

    /** 링크로 수락. 들어간 섬을 돌려준다. */
    @PostMapping("/api/invite-links/{token}/accept")
    MyIslandResponse accept(@PathVariable String token, @AuthenticationPrincipal AuthUser user) {
        return linkService.accept(token, user.userId());
    }
}
