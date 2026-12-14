package com.haruisland.admin.dto;

import com.haruisland.admin.domain.Notice;
import java.time.Instant;

/** 공지 목록의 한 줄. 내용은 상세에서만 준다. 프론트는 {@code createdAt}으로 새 공지를 표시한다. */
public record NoticeSummaryResponse(Long id, String title, boolean pinned, Instant createdAt) {

    public static NoticeSummaryResponse from(Notice notice) {
        return new NoticeSummaryResponse(notice.getId(), notice.getTitle(), notice.isPinned(), notice.getCreatedAt());
    }
}
