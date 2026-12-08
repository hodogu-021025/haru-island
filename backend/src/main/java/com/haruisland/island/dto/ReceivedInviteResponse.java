package com.haruisland.island.dto;

import java.time.Instant;

/** 내가 받은 대기 중 초대 한 건. {@code memberCount}는 그 섬의 지금 인원 (섬장 포함). */
public record ReceivedInviteResponse(
        Long inviteId, Long islandId, String islandName, String inviterNickname, long memberCount, Instant expiresAt) {}
