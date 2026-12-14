package com.haruisland.auth.dto;

/**
 * 탈퇴 경고 화면에 보여 줄, 탈퇴하면 사라지는 것들.
 *
 * @param islandName 함께 삭제되는 내 섬의 이름. 내 섬이 없으면 null
 * @param islandMemberCount 내 섬에서 나가게 되는 섬원 수 (나는 빼고 셈)
 * @param balance 삭제되는 재화 잔액
 */
public record WithdrawalPreviewResponse(String islandName, long islandMemberCount, long balance) {}
