package com.haruisland.common.security;

import java.time.Instant;

/**
 * 검증을 통과한 Access Token의 내용.
 *
 * @param familyId 로그인 한 번에 하나 생기는 ID
 * @param issuedAt 발급 시각 (초 단위). 강제 로그아웃 시각과 비교한다
 * @param expiresAt 만료 시각 (초 단위). WebSocket은 연결 중 이 시각이 지나면 연결을 끊는다
 */
public record AccessToken(long userId, Role role, String familyId, Instant issuedAt, Instant expiresAt) {}
