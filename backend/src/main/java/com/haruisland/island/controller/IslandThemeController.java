package com.haruisland.island.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.island.dto.ThemeRequest;
import com.haruisland.island.service.IslandThemeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 섬 테마 적용 (specs/shop.md "섬 테마 적용"). */
@RestController
@RequiredArgsConstructor
public class IslandThemeController {

    private final IslandThemeService themeService;

    /** 섬장이 가진 테마를 적용한다. {@code itemId}가 null이면 기본 테마. */
    @PutMapping("/api/islands/{islandId}/theme")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void apply(@PathVariable Long islandId, @RequestBody ThemeRequest request, @AuthenticationPrincipal AuthUser user) {
        themeService.apply(islandId, request.itemId(), user.userId());
    }
}
