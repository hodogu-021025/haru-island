package com.haruisland.island.dto;

import com.haruisland.island.domain.IslandInviteLink;
import java.time.Instant;

/** 지금 유효한 초대 링크가 있다는 표시. 섬장이 폐기할지 정할 때 쓴다. */
public record InviteLinkSummary(Instant createdAt, Instant expiresAt) {

    public static InviteLinkSummary from(IslandInviteLink link) {
        return new InviteLinkSummary(link.getCreatedAt(), link.getExpiresAt());
    }
}
