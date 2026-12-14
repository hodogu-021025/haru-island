package com.haruisland.admin.service;

import com.haruisland.admin.domain.AdminErrorCode;
import com.haruisland.admin.domain.Inquiry;
import com.haruisland.admin.domain.InquiryStatus;
import com.haruisland.admin.dto.CreateInquiryRequest;
import com.haruisland.admin.dto.InquiryListResponse;
import com.haruisland.admin.dto.InquiryResponse;
import com.haruisland.admin.dto.InquirySummaryResponse;
import com.haruisland.admin.repository.InquiryRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 사용자 쪽 문의: 쓰기, 내 목록, 내 상세 (specs/admin.md "문의"). */
@Service
@RequiredArgsConstructor
public class InquiryService {

    /** advisory lock의 첫 번째 값. 문의 쓰기를 뜻한다 (InquiryRepository#lockWritesOf). */
    private static final int WRITE_LOCK_NAMESPACE = 1001;

    private final InquiryRepository inquiryRepository;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;

    /**
     * 문의를 쓴다. 1시간 10건을 넘으면 {@code 429}, 답변을 기다리는 문의가 이미 {@link Inquiry#MAX_OPEN_PER_USER}개면
     * {@code 409 TOO_MANY_OPEN_INQUIRIES}.
     */
    @Transactional
    public InquiryResponse create(Long userId, CreateInquiryRequest request) {
        inquiryRepository.lockWritesOf(WRITE_LOCK_NAMESPACE, userId);
        if (request.requestId() != null) {
            Inquiry existing = inquiryRepository
                    .findByUserIdAndRequestId(userId, request.requestId())
                    .orElse(null);
            if (existing != null) {
                if (existing.getCategory() != request.category()
                        || !existing.getTitle().equals(request.title().strip())
                        || !existing.getContent().equals(request.content().strip())) {
                    throw new BusinessException(CommonErrorCode.CONFLICT, "같은 문의 요청에 다른 내용을 보낼 수 없어요");
                }
                return InquiryResponse.from(existing);
            }
        }
        if (inquiryRepository.countByUserIdAndStatus(userId, InquiryStatus.OPEN) >= Inquiry.MAX_OPEN_PER_USER) {
            throw new BusinessException(AdminErrorCode.TOO_MANY_OPEN_INQUIRIES);
        }
        // 시간당 횟수는 실제로 쓸 수 있을 때만 센다. 먼저 세면 열린 문의가 꽉 찬 회원이 409를 받는 동안에도 횟수가 깎여,
        // 관리자가 답한 뒤에도 한동안 429를 받는다.
        rateLimiter.checkUser("inquiry", userId, rateLimits.inquiry());
        Inquiry inquiry = inquiryRepository.save(
                Inquiry.write(userId, request.category(), request.title(), request.content(), request.requestId()));
        return InquiryResponse.from(inquiry);
    }

    /** 내 문의, 최근 것부터 {@code size}개. */
    @Transactional(readOnly = true)
    public InquiryListResponse listMine(Long userId, Long before, int size) {
        Limit limit = Limit.of(size + 1);
        List<Inquiry> rows = before == null
                ? inquiryRepository.findByUserIdOrderByIdDesc(userId, limit)
                : inquiryRepository.findByUserIdAndIdLessThanOrderByIdDesc(userId, before, limit);
        boolean hasMore = rows.size() > size;
        List<InquirySummaryResponse> items = (hasMore ? rows.subList(0, size) : rows)
                .stream().map(InquirySummaryResponse::from).toList();
        return new InquiryListResponse(items, hasMore);
    }

    /** 답변을 기다리는(OPEN) 문의 수. 관리자 대시보드의 "미처리 문의"다. {@code (status, id)} 인덱스로 센다. */
    @Transactional(readOnly = true)
    public long countOpen() {
        return inquiryRepository.countByStatus(InquiryStatus.OPEN);
    }

    /** 내 문의 상세. 없거나 남의 문의면 {@code 404}. */
    @Transactional(readOnly = true)
    public InquiryResponse getMine(Long userId, Long inquiryId) {
        return inquiryRepository
                .findByIdAndUserId(inquiryId, userId)
                .map(InquiryResponse::from)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }
}
