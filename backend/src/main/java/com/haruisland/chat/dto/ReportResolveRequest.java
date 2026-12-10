package com.haruisland.chat.dto;

import com.haruisland.chat.domain.ReportResolveAction;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 신고 처리 요청 (specs/admin.md {@code POST /api/admin/reports/{id}/resolve}).
 *
 * @param action 기각·경고·정지 중 하나
 * @param reason 사유. 경고면 사용자에게 그대로 보여 주므로 비울 수 없다. 기각·정지도 조치 이력에 남는다
 * @param suspendDays 정지 기간(일). {@code SUSPEND}일 때만 보고, 나머지는 보내도 무시한다
 */
public record ReportResolveRequest(
        @NotNull(message = "처리 방법을 선택해 주세요") ReportResolveAction action,
        @ReportDescription(message = "사유를 입력해 주세요") String reason,
        @Positive(message = "정지 기간은 1일 이상이어야 합니다")
                @Max(value = 365, message = "정지 기간은 365일을 넘을 수 없습니다")
                Integer suspendDays) {}