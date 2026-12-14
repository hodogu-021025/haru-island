package com.haruisland.chat.dto;

import com.haruisland.chat.domain.ReportStatus;

/**
 * 신고 처리 결과 (specs/admin.md {@code POST /api/admin/reports/{id}/resolve}).
 *
 * @param status 처리 뒤 신고 상태
 * @param autoSuspended 경고를 준 것이 설정값에 닿아 자동 정지까지 갔는지. 관리자 화면이 "경고 3회가 되어 정지되었습니다"를
 *     알리는 데 쓴다. 직접 정지({@code SUSPEND})는 자동이 아니므로 {@code false}다
 */
public record ReportResolveResponse(ReportStatus status, boolean autoSuspended) {}
