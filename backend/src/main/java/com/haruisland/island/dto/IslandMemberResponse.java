package com.haruisland.island.dto;

import com.haruisland.island.domain.IslandRole;
import com.haruisland.island.repository.MemberWithUser;

/** 섬 멤버 한 명. */
public record IslandMemberResponse(Long userId, String nickname, IslandRole role) {

    public static IslandMemberResponse from(MemberWithUser row) {
        return new IslandMemberResponse(
                row.user().getId(), row.user().displayName(), row.member().getRole());
    }
}
