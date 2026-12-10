package com.haruisland.chat.dto;

import com.haruisland.chat.domain.Report;
import com.haruisland.chat.domain.ReportReason;
import com.haruisland.chat.domain.ReportStatus;
import com.haruisland.chat.domain.ReportTargetType;
import java.time.Instant;

/**
 * 관리자 신고 목록의 한 줄. 복사해 둔 원문까지 함께 준다 — 관리자가 기각·경고·정지를 고르는 근거라 상세를 따로 두지 않았다
 * (specs/admin.md "복사된 원문 확인").
 *
 * @param targetId 신고 대상. 회원 신고면 회원 번호, 메시지 신고면 메시지 번호
 * @param description 신고자가 쓴 설명. 사유만 고르고 비웠으면 null
 * @param copiedContent 메시지 신고면 신고할 때 복사해 둔 원문, 회원 신고면 null
 * @param reporterName 신고한 회원의 이름. 탈퇴했으면 "탈퇴한 사용자"
 * @param resolvedBy 처리한 관리자. 아직 처리 전이면 null
 * @param resolvedByName 처리한 관리자의 이름. 아직 처리 전이면 null
 */
public record AdminReportSummaryResponse(
        Long id,
        ReportTargetType targetType,
        Long targetId,
        ReportReason reason,
        String description,
        String copiedContent,
        ReportStatus status,
        Long reporterId,
        String reporterName,
        Long resolvedBy,
        String resolvedByName,
        Instant createdAt,
        Instant resolvedAt) {

    public static AdminReportSummaryResponse of(Report report, String reporterName, String resolvedByName) {
        return new AdminReportSummaryResponse(
                report.getId(),
                report.getTargetType(),
                report.getTargetId(),
                report.getReason(),
                report.getDescription(),
                report.getCopiedContent(),
                report.getStatus(),
                report.getReporterId(),
                reporterName,
                report.getResolvedBy(),
                resolvedByName,
                report.getCreatedAt(),
                report.getResolvedAt());
    }
}
