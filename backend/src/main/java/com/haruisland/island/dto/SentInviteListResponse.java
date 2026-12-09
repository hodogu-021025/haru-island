package com.haruisland.island.dto;

import java.util.List;

/** 섬이 보낸 대기 중 초대 목록. 보낸 순서대로. */
public record SentInviteListResponse(List<SentInviteResponse> items) {}
