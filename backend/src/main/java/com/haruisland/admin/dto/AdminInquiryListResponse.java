package com.haruisland.admin.dto;

import java.util.List;

/** 관리자 문의 목록, 최근 것부터. {@code hasMore}면 마지막 항목의 id를 {@code before}로 넘겨 다음 쪽을 받는다. */
public record AdminInquiryListResponse(List<AdminInquirySummaryResponse> items, boolean hasMore) {}
