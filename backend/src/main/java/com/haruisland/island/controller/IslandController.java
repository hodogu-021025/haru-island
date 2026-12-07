package com.haruisland.island.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.island.dto.IslandDetailResponse;
import com.haruisland.island.dto.MyIslandListResponse;
import com.haruisland.island.service.IslandService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/islands")
public class IslandController {

    private final IslandService islandService;

    /** 내가 속한 섬 목록 (최대 2개). 프론트는 여기서 내 섬 번호를 알아 섬에 들어간다. */
    @GetMapping("/me")
    MyIslandListResponse myIslands(@AuthenticationPrincipal AuthUser user) {
        return islandService.myIslands(user.userId());
    }

    /** 섬 정보와 멤버 목록. 섬 멤버만. */
    @GetMapping("/{islandId}")
    IslandDetailResponse island(@PathVariable Long islandId, @AuthenticationPrincipal AuthUser user) {
        return islandService.getIsland(islandId, user.userId());
    }
}
