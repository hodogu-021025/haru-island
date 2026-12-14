package com.haruisland.admin.dto;

import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import java.time.Instant;

/**
 * 조치 이력 한 건.
 *
 * @param adminName 조치한 관리자의 닉네임 (탈퇴했으면 "탈퇴한 사용자")
 * @param targetName 대상이 회원이면 그 회원의 닉네임, 아니면 null
 */
public record AdminActionResponse(
        Long id,
        Instant createdAt,
        Long adminId,
        String adminName,
        AdminActionType actionType,
        AdminTargetType targetType,
        Long targetId,
        String targetName,
        String reason) {}
