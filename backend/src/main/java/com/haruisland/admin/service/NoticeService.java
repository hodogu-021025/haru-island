package com.haruisland.admin.service;

import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminErrorCode;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.admin.domain.Notice;
import com.haruisland.admin.dto.NoticeListResponse;
import com.haruisland.admin.dto.NoticeRequest;
import com.haruisland.admin.dto.NoticeResponse;
import com.haruisland.admin.dto.NoticeSummaryResponse;
import com.haruisland.admin.repository.NoticeRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 공지: 사용자 목록·상세, 관리자 쓰기·고치기·지우기 (specs/admin.md "공지사항"). 관리자 조치는 같은 트랜잭션에서 이력에 남긴다. */
@Service
@RequiredArgsConstructor
public class NoticeService {

    /** advisory lock의 첫 번째 값. 공지 고정을 뜻한다 (NoticeRepository#lockPinChanges). */
    private static final int PIN_LOCK_NAMESPACE = 1002;

    private final NoticeRepository noticeRepository;
    private final AdminActionService actionService;
    private final AppTime appTime;

    /** 첫 쪽의 고정 공지와 일반 공지는 같은 시점의 상태를 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public NoticeListResponse list(Long before, int size) {
        List<NoticeSummaryResponse> pinned = before == null
                ? noticeRepository.findByPinnedTrueAndDeletedAtIsNullOrderByIdDesc().stream()
                        .map(NoticeSummaryResponse::from)
                        .toList()
                : List.of();
        Limit limit = Limit.of(size + 1);
        List<Notice> rows = before == null
                ? noticeRepository.findByPinnedFalseAndDeletedAtIsNullOrderByIdDesc(limit)
                : noticeRepository.findByPinnedFalseAndDeletedAtIsNullAndIdLessThanOrderByIdDesc(before, limit);
        boolean hasMore = rows.size() > size;
        List<NoticeSummaryResponse> items = (hasMore ? rows.subList(0, size) : rows)
                .stream().map(NoticeSummaryResponse::from).toList();
        return new NoticeListResponse(pinned, items, hasMore);
    }

    /** 공지 상세. 없거나 지운 공지면 {@code 404}. */
    @Transactional(readOnly = true)
    public NoticeResponse get(Long noticeId) {
        return noticeRepository
                .findByIdAndDeletedAtIsNull(noticeId)
                .map(NoticeResponse::from)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    /** 공지를 쓴다. 고정하려는데 이미 {@link Notice#MAX_PINNED}개면 {@code 409 TOO_MANY_PINNED_NOTICES}. */
    @Transactional
    public NoticeResponse create(Long adminId, NoticeRequest request) {
        if (request.pinned()) {
            checkCanPin();
        }
        Notice notice =
                noticeRepository.save(Notice.write(adminId, request.title(), request.content(), request.pinned()));
        actionService.record(
                adminId, AdminActionType.NOTICE_CREATE, AdminTargetType.NOTICE, notice.getId(), notice.getTitle());
        return NoticeResponse.from(notice);
    }

    /**
     * 공지를 고친다. 없거나 지운 공지면 {@code 404}. 고정 안 된 공지를 고정하려는데 이미 {@link Notice#MAX_PINNED}개면 {@code 409
     * TOO_MANY_PINNED_NOTICES}.
     *
     * <p>잠그는 순서는 고정 잠금 → 공지 행이다. 지우기는 공지 행만 잠그므로 서로 기다리며 멈추지 않는다.
     */
    @Transactional
    public NoticeResponse update(Long adminId, Long noticeId, NoticeRequest request) {
        if (request.pinned()) {
            noticeRepository.lockPinChanges(PIN_LOCK_NAMESPACE);
        }
        Notice notice = findVisibleForUpdate(noticeId);
        if (request.pinned()
                && !notice.isPinned()
                && noticeRepository.countByPinnedTrueAndDeletedAtIsNull() >= Notice.MAX_PINNED) {
            throw new BusinessException(AdminErrorCode.TOO_MANY_PINNED_NOTICES);
        }
        String previousTitle = notice.getTitle();
        notice.rewrite(request.title(), request.content(), request.pinned());
        // 응답의 고친 시각이 저장된 값과 같도록 바로 반영한다.
        noticeRepository.flush();
        // 고친 뒤 지우면 처음 내용이 남지 않으므로, 제목이 바뀌었으면 이전 제목도 이력에 남긴다.
        String reason =
                previousTitle.equals(notice.getTitle()) ? notice.getTitle() : previousTitle + " → " + notice.getTitle();
        actionService.record(adminId, AdminActionType.NOTICE_UPDATE, AdminTargetType.NOTICE, notice.getId(), reason);
        return NoticeResponse.from(notice);
    }

    /** 공지를 지운다 (지운 표시, 고정도 풂). 없거나 이미 지운 공지면 {@code 404}. */
    @Transactional
    public void delete(Long adminId, Long noticeId) {
        Notice notice = findVisibleForUpdate(noticeId);
        notice.delete(adminId, appTime.now());
        actionService.record(
                adminId, AdminActionType.NOTICE_DELETE, AdminTargetType.NOTICE, notice.getId(), notice.getTitle());
    }

    private void checkCanPin() {
        noticeRepository.lockPinChanges(PIN_LOCK_NAMESPACE);
        if (noticeRepository.countByPinnedTrueAndDeletedAtIsNull() >= Notice.MAX_PINNED) {
            throw new BusinessException(AdminErrorCode.TOO_MANY_PINNED_NOTICES);
        }
    }

    private Notice findVisibleForUpdate(Long noticeId) {
        return noticeRepository
                .findByIdForUpdate(noticeId)
                .filter(notice -> !notice.isDeleted())
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }
}
