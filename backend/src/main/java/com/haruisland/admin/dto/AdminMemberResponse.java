package com.haruisland.admin.dto;

import com.haruisland.auth.domain.UserStatus;
import com.haruisland.common.security.Role;
import java.time.Instant;

/**
 * 회원 목록의 한 줄.
 *
 * @param nickname 탈퇴한 회원은 "탈퇴한 사용자"
 * @param suspendedUntil 정지 기한. 정지가 아니거나 기한 없는 정지면 null
 * @param createdAt 가입 시각
 */
public record AdminMemberResponse(
        Long id, String nickname, Role role, UserStatus status, Instant suspendedUntil, Instant createdAt) {}
