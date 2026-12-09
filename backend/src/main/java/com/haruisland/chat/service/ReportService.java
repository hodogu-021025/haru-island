package com.haruisland.chat.service;

import com.haruisland.chat.domain.ChatErrorCode;
import com.haruisland.chat.domain.ChatMessage;
import com.haruisland.chat.domain.Report;
import com.haruisland.chat.dto.ReportCreateRequest;
import com.haruisland.chat.dto.ReportResponse;
import com.haruisland.chat.repository.ChatMessageRepository;
import com.haruisland.chat.repository.ChatUserRepository;
import com.haruisland.chat.repository.ReportRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 신고 접수 (specs/admin.md "신고"). 사용자는 넣기만 하고, 처리는 관리자 쪽이다. */
@Service
@RequiredArgsConstructor
public class ReportService {

    private final ReportRepository reportRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatUserRepository chatUserRepository;

    /**
     * 신고를 넣는다. 메시지 신고면 그때 원문을 복사해 둔다 (specs/admin.md "메시지 신고면 서버가 원문을 복사").
     *
     * @throws BusinessException 없는 회원·메시지면 {@code 404 NOT_FOUND}, 같은 대상을 다시 신고하면 {@code 409
     *     ALREADY_REPORTED}
     */
    @Transactional
    public ReportResponse create(Long reporterId, ReportCreateRequest request) {
        Long targetId = request.targetId();
        Report report = switch (request.targetType()) {
            case USER -> {
                requireUser(targetId);
                yield Report.ofUser(reporterId, targetId, request.reason(), request.description());
            }
            case CHAT_MESSAGE ->
                Report.ofChatMessage(
                        reporterId, targetId, request.reason(), request.description(), contentOf(targetId));
        };
        // DB에도 unique가 있지만 그건 동시 요청용 마지막 방패다. 보통은 여기서 걸러 409를 깔끔하게 돌려준다.
        if (reportRepository.existsByReporterIdAndTargetTypeAndTargetId(reporterId, request.targetType(), targetId)) {
            throw new BusinessException(ChatErrorCode.ALREADY_REPORTED);
        }
        return ReportResponse.from(reportRepository.save(report));
    }

    /** 없는 회원이면 404. 탈퇴한 회원은 행이 익명화로 남으므로 신고할 수 있다. */
    private void requireUser(Long userId) {
        if (!chatUserRepository.existsById(userId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND);
        }
    }

    /** 신고할 때 복사해 둘 원문. 가린 메시지도 원문을 복사한다 — 관리자가 판단할 근거이기 때문이다. */
    private String contentOf(Long messageId) {
        return chatMessageRepository
                .findById(messageId)
                .map(ChatMessage::getContent)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }
}
