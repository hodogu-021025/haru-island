package com.haruisland.island.dto;

import java.util.List;

/**
 * 섬이 보낸 대기 중 초대 목록(보낸 순서대로)과 지금 유효한 초대 링크.
 *
 * @param inviteLink 유효한 링크가 없으면 {@code null}. 토큰 원문은 만들 때만 보여 주므로 여기에는 없다.
 */
public record SentInviteListResponse(List<SentInviteResponse> items, InviteLinkSummary inviteLink) {}
