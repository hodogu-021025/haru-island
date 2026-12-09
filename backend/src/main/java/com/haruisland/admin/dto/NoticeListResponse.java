package com.haruisland.admin.dto;

import java.util.List;

/**
 * 공지 목록.
 *
 * @param pinned 고정 공지 전부, 최근 것부터. 첫 쪽({@code before} 없음)에만 담고 다음 쪽에서는 비어 있다
 * @param items 고정 안 된 공지, 최근 것부터. 다음 쪽은 마지막 항목의 id를 {@code before}로 넘겨 받는다
 */
public record NoticeListResponse(
        List<NoticeSummaryResponse> pinned, List<NoticeSummaryResponse> items, boolean hasMore) {}
