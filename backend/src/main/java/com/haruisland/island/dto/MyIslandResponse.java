package com.haruisland.island.dto;

import com.haruisland.island.domain.IslandMember;
import com.haruisland.island.domain.IslandRole;

/**
 * 내가 속한 섬 하나.
 *
 * @param role 그 섬에서 내 역할 ({@code OWNER}: 내 섬, {@code MEMBER}: 초대받은 섬)
 * @param theme 적용한 섬 테마의 이름 (예: sunset). null이면 기본 테마
 */
public record MyIslandResponse(Long islandId, String name, IslandRole role, String theme) {

    public static MyIslandResponse of(IslandMember membership, String theme) {
        return new MyIslandResponse(
                membership.getIsland().getId(), membership.getIsland().getName(), membership.getRole(), theme);
    }
}
