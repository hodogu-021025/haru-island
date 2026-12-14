package com.haruisland.island.dto;

import com.haruisland.island.repository.InviteWithUser;
import java.time.Instant;

/** 섬이 보낸 대기 중 초대 한 건. 섬장이 취소할 대상을 보여 줄 때 쓴다. */
public record SentInviteResponse(Long inviteId, Long userId, String nickname, Instant expiresAt) {

    public static SentInviteResponse from(InviteWithUser row) {
        return new SentInviteResponse(
                row.invite().getId(),
                row.user().getId(),
                row.user().displayName(),
                row.invite().getExpiresAt());
    }
}
