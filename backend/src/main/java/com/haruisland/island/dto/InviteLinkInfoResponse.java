package com.haruisland.island.dto;

import java.time.Instant;

/** 초대 링크를 연 사람에게 보여 줄 섬 정보. {@code memberCount}는 지금 섬 인원. */
public record InviteLinkInfoResponse(
        Long islandId, String islandName, String ownerNickname, long memberCount, Instant expiresAt) {}
