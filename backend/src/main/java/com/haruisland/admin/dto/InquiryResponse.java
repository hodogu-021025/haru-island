package com.haruisland.admin.dto;

import com.haruisland.admin.domain.Inquiry;
import com.haruisland.admin.domain.InquiryCategory;
import com.haruisland.admin.domain.InquiryStatus;
import java.time.Instant;

/**
 * 내 문의 상세. 답변한 관리자는 사용자에게 보여 주지 않는다.
 *
 * @param answer 답변. 아직 없으면 null
 * @param answeredAt 답변 시각. 아직 없으면 null
 */
public record InquiryResponse(
        Long id,
        InquiryCategory category,
        String title,
        String content,
        InquiryStatus status,
        String answer,
        Instant createdAt,
        Instant answeredAt) {

    public static InquiryResponse from(Inquiry inquiry) {
        return new InquiryResponse(
                inquiry.getId(),
                inquiry.getCategory(),
                inquiry.getTitle(),
                inquiry.getContent(),
                inquiry.getStatus(),
                inquiry.getAnswer(),
                inquiry.getCreatedAt(),
                inquiry.getAnsweredAt());
    }
}
