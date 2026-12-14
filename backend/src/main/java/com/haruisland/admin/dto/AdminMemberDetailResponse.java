package com.haruisland.admin.dto;

import com.haruisland.auth.domain.UserStatus;
import com.haruisland.common.security.Role;
import java.time.Instant;

/**
 * 회원 상세. 일정·하루 기록 같은 개인 기록은 넣지 않는다 (specs/admin.md "관리자도 개인 기록은 보지 못합니다").
 *
 * @param nickname 탈퇴한 회원은 "탈퇴한 사용자"
 * @param suspendedUntil 정지 기한. 정지가 아니거나 기한 없는 정지면 null
 * @param createdAt 가입 시각
 * @param withdrawnAt 탈퇴 시각. 탈퇴하지 않았으면 null
 * @param warningCount 받은 경고 수 (회원이 확인했는지와 상관없이 전부. {@code ChatFacade.countWarnings})
 * @param islandCount 지금 속한 섬 수 (섬장인 내 섬 포함, 나간 섬 제외. {@code IslandFacade.countIslandsOf})
 */
public record AdminMemberDetailResponse(
        Long id,
        String nickname,
        Role role,
        UserStatus status,
        Instant suspendedUntil,
        Instant createdAt,
        Instant withdrawnAt,
        long warningCount,
        long islandCount) {}
