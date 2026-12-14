package com.haruisland.chat.dto;

import java.util.List;

/** 관리자 신고 목록, 최근 것부터. {@code hasMore}면 마지막 항목의 id를 {@code before}로 넘겨 다음 쪽을 받는다. */
public record AdminReportListResponse(List<AdminReportSummaryResponse> items, boolean hasMore) {}
