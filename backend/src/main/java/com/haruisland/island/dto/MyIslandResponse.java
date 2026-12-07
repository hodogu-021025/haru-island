package com.haruisland.island.dto;

import com.haruisland.island.domain.IslandMember;
import com.haruisland.island.domain.IslandRole;

/** 내가 속한 섬 하나. {@code role}은 그 섬에서 내 역할 ({@code OWNER}: 내 섬, {@code MEMBER}: 초대받은 섬). */
public record MyIslandResponse(Long islandId, String name, IslandRole role) {

    public static MyIslandResponse from(IslandMember membership) {
        return new MyIslandResponse(
                membership.getIsland().getId(), membership.getIsland().getName(), membership.getRole());
    }
}
