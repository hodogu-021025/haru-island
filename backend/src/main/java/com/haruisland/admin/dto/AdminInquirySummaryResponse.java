package com.haruisland.admin.dto;

import com.haruisland.admin.domain.Inquiry;
import com.haruisland.admin.domain.InquiryCategory;
import com.haruisland.admin.domain.InquiryStatus;
import java.time.Instant;

/**
 * 관리자 문의 목록의 한 줄. 내용과 답변은 상세에서만 준다.
 *
 * @param authorName 쓴 회원의 이름. 탈퇴했으면 "탈퇴한 사용자"
 * @param answeredAt 답변 시각. 아직 없으면 null
 */
public record AdminInquirySummaryResponse(
        Long id,
        InquiryCategory category,
        String title,
        InquiryStatus status,
        Long authorId,
        String authorName,
        Instant createdAt,
        Instant answeredAt) {

    public static AdminInquirySummaryResponse of(Inquiry inquiry, String authorName) {
        return new AdminInquirySummaryResponse(
                inquiry.getId(),
                inquiry.getCategory(),
                inquiry.getTitle(),
                inquiry.getStatus(),
                inquiry.getUserId(),
                authorName,
                inquiry.getCreatedAt(),
                inquiry.getAnsweredAt());
    }
}
