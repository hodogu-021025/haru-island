package com.haruisland.world;

import java.time.Instant;

/**
 * 지금 접속해 있는 사람 하나 ({@link WorldFacade#onlineUsers}). 관리자 "현재 접속자"에 쓴다 (specs/admin.md).
 *
 * @param islandId 지금 들어가 있는 섬. 섬에 들어가지 않았으면 null
 * @param connected 실시간 연결이 열려 있는지. 연결이 끊겨 퇴장 대기 중이거나, 닫혔지만 1분 만료 확인 전이라 매핑에 남은 연결이면 false
 * @param connectedAt 연결한 시각. {@code connected}가 false면 null
 */
public record OnlineUser(Long userId, Long islandId, boolean connected, Instant connectedAt) {}
