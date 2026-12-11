package com.haruisland.chat.dto;

import com.haruisland.chat.domain.Report;
import com.haruisland.chat.domain.ReportReason;
import com.haruisland.chat.domain.ReportStatus;
import com.haruisland.chat.domain.ReportTargetType;
import java.time.Instant;

/**
 * 넣은 신고 하나 (specs/admin.md {@code POST /api/reports}).
 *
 * <p>복사한 원문은 넣지 않는다. 가린 메시지를 신고하면 그 원문이 신고자에게 되돌아가, 관리자가 가린 글을 다시 보여 주는 꼴이 된다. 복사본은 관리자
 * 화면에서만 본다.
 */
public record ReportResponse(
        Long id,
        ReportTargetType targetType,
        Long targetId,
        ReportReason reason,
        String description,
        ReportStatus status,
        Instant createdAt) {

    public static ReportResponse from(Report report) {
        return new ReportResponse(
                report.getId(),
                report.getTargetType(),
                report.getTargetId(),
                report.getReason(),
                report.getDescription(),
                report.getStatus(),
                report.getCreatedAt());
    }
}
