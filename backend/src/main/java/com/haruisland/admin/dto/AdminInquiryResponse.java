package com.haruisland.admin.dto;

import com.haruisland.admin.domain.Inquiry;
import com.haruisland.admin.domain.InquiryCategory;
import com.haruisland.admin.domain.InquiryStatus;
import java.time.Instant;

/**
 * 관리자가 보는 문의 상세. 사용자 상세와 달리 쓴 회원과 답변한 관리자를 함께 준다.
 *
 * @param authorName 쓴 회원의 이름. 탈퇴했으면 "탈퇴한 사용자"
 * @param answer 답변. 아직 없으면 null
 * @param answeredById 답변한 관리자. 아직 없으면 null
 * @param answeredByName 답변한 관리자의 이름. 아직 없으면 null
 */
public record AdminInquiryResponse(
        Long id,
        InquiryCategory category,
        String title,
        String content,
        InquiryStatus status,
        Long authorId,
        String authorName,
        String answer,
        Long answeredById,
        String answeredByName,
        Instant createdAt,
        Instant answeredAt) {

    public static AdminInquiryResponse of(Inquiry inquiry, String authorName, String answeredByName) {
        return new AdminInquiryResponse(
                inquiry.getId(),
                inquiry.getCategory(),
                inquiry.getTitle(),
                inquiry.getContent(),
                inquiry.getStatus(),
                inquiry.getUserId(),
                authorName,
                inquiry.getAnswer(),
                inquiry.getAnsweredBy(),
                answeredByName,
                inquiry.getCreatedAt(),
                inquiry.getAnsweredAt());
    }
}
