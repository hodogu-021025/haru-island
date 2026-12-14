package com.haruisland.island.dto;

import java.util.List;

/** 내가 받은 대기 중 초대 목록. 받은 순서대로. */
public record ReceivedInviteListResponse(List<ReceivedInviteResponse> items) {}
