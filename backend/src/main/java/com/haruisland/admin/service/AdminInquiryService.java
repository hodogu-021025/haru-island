package com.haruisland.admin.service;

import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.admin.domain.Inquiry;
import com.haruisland.admin.domain.InquiryStatus;
import com.haruisland.admin.dto.AdminInquiryListResponse;
import com.haruisland.admin.dto.AdminInquiryResponse;
import com.haruisland.admin.dto.AdminInquirySummaryResponse;
import com.haruisland.admin.repository.AdminUserRepository;
import com.haruisland.admin.repository.InquiryRepository;
import com.haruisland.auth.domain.User;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 쪽 문의: 목록, 상세, 답변, 처리 상태 바꾸기 (specs/admin.md "문의"). 답변과 상태 바꾸기는 조치 이력에 남긴다. */
@Service
@RequiredArgsConstructor
public class AdminInquiryService {

    private final InquiryRepository inquiryRepository;
    private final AdminUserRepository userRepository;
    private final AdminActionService actionService;
    private final AppTime appTime;

    /** 문의 목록, 최근 것부터 {@code size}개. {@code status}가 null이면 모든 상태. */
    @Transactional(readOnly = true)
    public AdminInquiryListResponse list(InquiryStatus status, Long before, int size) {
        Limit limit = Limit.of(size + 1);
        List<Inquiry> rows;
        if (status == null) {
            rows = before == null
                    ? inquiryRepository.findAllByOrderByIdDesc(limit)
                    : inquiryRepository.findByIdLessThanOrderByIdDesc(before, limit);
        } else {
            rows = before == null
                    ? inquiryRepository.findByStatusOrderByIdDesc(status, limit)
                    : inquiryRepository.findByStatusAndIdLessThanOrderByIdDesc(status, before, limit);
        }
        boolean hasMore = rows.size() > size;
        List<Inquiry> page = hasMore ? rows.subList(0, size) : rows;
        Map<Long, User> users = usersOf(page.stream().map(Inquiry::getUserId).toList());
        List<AdminInquirySummaryResponse> items = page.stream()
                .map(inquiry -> AdminInquirySummaryResponse.of(inquiry, nameOf(users.get(inquiry.getUserId()))))
                .toList();
        return new AdminInquiryListResponse(items, hasMore);
    }

    /** 문의 상세. 없으면 {@code 404}. */
    @Transactional(readOnly = true)
    public AdminInquiryResponse get(Long inquiryId) {
        Inquiry inquiry = inquiryRepository
                .findById(inquiryId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        return toResponse(inquiry);
    }

    /**
     * 문의에 답변한다. 상태는 {@code ANSWERED}가 된다 (답변 없이 닫힌 문의도 다시 열림). 없으면 {@code 404}, 이미 답변이 있으면 덮어쓰지 않고
     * {@code 409 CONFLICT} (두 관리자가 함께 답할 때 나중 쪽도 여기에 걸린다).
     */
    @Transactional
    public AdminInquiryResponse answer(Long adminId, Long inquiryId, String answer) {
        Inquiry inquiry = findForUpdate(inquiryId);
        if (inquiry.isAnswered()) {
            throw new BusinessException(CommonErrorCode.CONFLICT, "이미 답변한 문의입니다");
        }
        inquiry.answer(adminId, answer, appTime.now());
        actionService.record(
                adminId, AdminActionType.INQUIRY_ANSWER, AdminTargetType.INQUIRY, inquiry.getId(), inquiry.getTitle());
        return toResponse(inquiry);
    }

    /**
     * 처리 상태를 바꾼다: 닫기({@code CLOSED}), 또는 닫은 문의를 다시 열기 (답변이 없으면 {@code OPEN}, 있으면 {@code ANSWERED}). 지금
     * 상태와 같으면 아무것도 하지 않고 이력도 남기지 않는다 (이미 닫힌 문의의 사유도 바꾸지 않음). 지금 상태와 맞지 않으면 {@code 409 CONFLICT} (대개
     * 그사이 다른 관리자가 답변한 경우).
     *
     * <p>닫을 때 {@code closeReason}이 있으면 문의에 남기고 조치 이력 사유에도 붙인다 ({@code OPEN → CLOSED: 광고}). 다시 열면 지운다.
     */
    @Transactional
    public AdminInquiryResponse changeStatus(Long adminId, Long inquiryId, InquiryStatus next, String closeReason) {
        Inquiry inquiry = findForUpdate(inquiryId);
        InquiryStatus previous = inquiry.getStatus();
        if (previous == next) {
            return toResponse(inquiry);
        }
        if (!inquiry.changeStatus(next, closeReason)) {
            throw new BusinessException(
                    CommonErrorCode.CONFLICT,
                    next == InquiryStatus.OPEN ? "답변한 문의는 OPEN으로 되돌릴 수 없습니다" : "답변이 없는 문의는 답변을 달아야 ANSWERED가 됩니다");
        }
        actionService.record(
                adminId,
                AdminActionType.INQUIRY_STATUS_CHANGE,
                AdminTargetType.INQUIRY,
                inquiry.getId(),
                inquiry.getCloseReason() == null
                        ? previous + " → " + next
                        : previous + " → " + next + ": " + inquiry.getCloseReason());
        return toResponse(inquiry);
    }

    private Inquiry findForUpdate(Long inquiryId) {
        return inquiryRepository
                .findByIdForUpdate(inquiryId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    private AdminInquiryResponse toResponse(Inquiry inquiry) {
        Set<Long> ids = new HashSet<>();
        ids.add(inquiry.getUserId());
        if (inquiry.getAnsweredBy() != null) {
            ids.add(inquiry.getAnsweredBy());
        }
        Map<Long, User> users = usersOf(ids);
        String answeredByName = inquiry.getAnsweredBy() == null ? null : nameOf(users.get(inquiry.getAnsweredBy()));
        return AdminInquiryResponse.of(inquiry, nameOf(users.get(inquiry.getUserId())), answeredByName);
    }

    /** 이름을 한 번에 읽는다 (행마다 조회하지 않게). */
    private Map<Long, User> usersOf(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllByIdIn(new HashSet<>(ids)).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private static String nameOf(User user) {
        return user == null ? null : user.displayName();
    }
}
