package com.haruisland.admin.dto;

import com.haruisland.admin.domain.Inquiry;
import com.haruisland.admin.domain.InquiryCategory;
import com.haruisland.admin.domain.InquiryStatus;
import java.time.Instant;

/** 내 문의 목록의 한 줄. 내용과 답변은 상세에서만 준다. */
public record InquirySummaryResponse(
        Long id, InquiryCategory category, String title, InquiryStatus status, Instant createdAt, Instant answeredAt) {

    public static InquirySummaryResponse from(Inquiry inquiry) {
        return new InquirySummaryResponse(
                inquiry.getId(),
                inquiry.getCategory(),
                inquiry.getTitle(),
                inquiry.getStatus(),
                inquiry.getCreatedAt(),
                inquiry.getAnsweredAt());
    }
}
