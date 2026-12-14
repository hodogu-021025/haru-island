package com.haruisland.admin.dto;

import com.haruisland.admin.domain.Notice;
import java.time.Instant;

/** 공지 상세. 쓴 관리자는 보여 주지 않는다. */
public record NoticeResponse(
        Long id, String title, String content, boolean pinned, Instant createdAt, Instant updatedAt) {

    public static NoticeResponse from(Notice notice) {
        return new NoticeResponse(
                notice.getId(),
                notice.getTitle(),
                notice.getContent(),
                notice.isPinned(),
                notice.getCreatedAt(),
                notice.getUpdatedAt());
    }
}
