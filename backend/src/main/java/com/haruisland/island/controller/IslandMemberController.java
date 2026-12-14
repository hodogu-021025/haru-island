package com.haruisland.island.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.island.service.IslandMembershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 섬 나가기 · 내보내기 (specs/island.md). */
@RestController
@RequiredArgsConstructor
public class IslandMemberController {

    private final IslandMembershipService membershipService;

    /** 섬에서 나간다. 섬원만. */
    @DeleteMapping("/api/islands/{islandId}/members/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void leave(@PathVariable Long islandId, @AuthenticationPrincipal AuthUser user) {
        membershipService.leave(islandId, user.userId());
    }

    /** 섬원을 내보낸다. 섬장만. */
    @DeleteMapping("/api/islands/{islandId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void kick(@PathVariable Long islandId, @PathVariable Long userId, @AuthenticationPrincipal AuthUser user) {
        membershipService.kick(islandId, userId, user.userId());
    }
}
