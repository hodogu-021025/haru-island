package com.haruisland.chat.dto;

import com.haruisland.chat.domain.ReportReason;
import com.haruisland.chat.domain.ReportTargetType;
import jakarta.validation.constraints.NotNull;

/**
 * 신고 요청 (specs/admin.md {@code POST /api/reports}).
 *
 * <p>신고자는 로그인 정보에서 알아낸다. 메시지 신고면 서버가 원문을 복사하므로 받지 않는다.
 *
 * @param targetId 대상 행의 id. 회원 신고면 회원 id, 메시지 신고면 메시지 id
 * @param description 선택. 사유만 고르고 비워 둘 수 있다
 */
public record ReportCreateRequest(
        @NotNull(message = "신고 대상 종류를 선택해 주세요") ReportTargetType targetType,
        @NotNull(message = "신고 대상을 선택해 주세요") Long targetId,
        @NotNull(message = "신고 사유를 선택해 주세요") ReportReason reason,
        @ReportDescription String description) {}
