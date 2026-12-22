package com.haruisland.admin.dto;

import java.time.Instant;

/**
 * 현재 접속자 한 사람 (specs/admin.md "현재 접속자").
 *
 * @param nickname 탈퇴한 회원은 "탈퇴한 사용자"
 * @param islandId 지금 들어가 있는 섬. 섬에 들어가기 전이면 null
 * @param islandName 그 섬의 이름. 섬에 들어가기 전이거나 섬이 지워졌으면 null
 * @param connected 실시간 연결이 열려 있는지. 연결이 끊겼지만 섬에 남아 있거나(5초 퇴장 대기), 닫혔지만 정리 전이면 false
 * @param connectedAt 연결한 시각. {@code connected}가 false면 null
 */
public record AdminSessionResponse(
        Long userId, String nickname, Long islandId, String islandName, boolean connected, Instant connectedAt) {}
