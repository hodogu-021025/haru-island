package com.haruisland.chat.service;

import com.haruisland.chat.domain.ChatErrorCode;
import com.haruisland.chat.domain.ChatMessage;
import com.haruisland.chat.domain.Report;
import com.haruisland.chat.domain.ReportStatus;
import com.haruisland.chat.dto.ReportCreateRequest;
import com.haruisland.chat.dto.ReportResponse;
import com.haruisland.chat.repository.ChatMessageRepository;
import com.haruisland.chat.repository.ChatUserRepository;
import com.haruisland.chat.repository.ReportRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.island.IslandFacade;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 신고 접수 (specs/admin.md "신고"). 사용자는 넣기만 하고, 처리는 관리자 쪽이다. */
@Service
@RequiredArgsConstructor
public class ReportService {

    /** 호출 제한 이름 (specs/rate-limit.md "신고·문의 작성", 1시간 10건). */
    private static final String RATE_LIMIT_NAME = "report";

    private final ReportRepository reportRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatUserRepository chatUserRepository;
    private final IslandFacade islandFacade;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;

    /**
     * 신고를 넣는다. 메시지 신고면 그때 원문을 복사해 둔다 (specs/admin.md "메시지 신고면 서버가 원문을 복사").
     *
     * @throws BusinessException 자기 자신이나 자기가 쓴 메시지를 신고하면 {@code 400 INVALID_INPUT}, 없는 회원·메시지이거나
     *     그 메시지가 있는 섬의 멤버가 아니면 {@code 404 NOT_FOUND}, 같은 대상을 다시 신고하면 {@code 409
     *     ALREADY_REPORTED}, 1시간 10건을 넘으면 {@code 429 TOO_MANY_REQUESTS}
     */
    @Transactional
    public ReportResponse create(Long reporterId, ReportCreateRequest request) {
        Long targetId = request.targetId();
        Report report = switch (request.targetType()) {
            case USER -> {
                requireNotSelf(targetId.equals(reporterId));
                requireUser(targetId);
                yield Report.ofUser(reporterId, targetId, request.reason(), request.description());
            }
            case CHAT_MESSAGE -> {
                // 내용도 쓰고 작성자와 섬도 봐야 해서 행을 한 번만 읽어 셋 다 쓴다.
                ChatMessage message = chatMessageRepository
                        .findById(targetId)
                        .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
                requireIslandMember(message.getIslandId(), reporterId);
                requireNotSelf(message.isWrittenBy(reporterId));
                // 가린 메시지도 원문을 복사한다 — 관리자가 가릴 만했는지 판단할 근거이기 때문이다.
                yield Report.ofChatMessage(
                        reporterId, targetId, request.reason(), request.description(), message.getContent());
            }
        };
        // DB에도 unique가 있지만 그건 동시 요청용 마지막 방패다. 보통은 여기서 걸러 409를 깔끔하게 돌려준다.
        if (reportRepository.existsByReporterIdAndTargetTypeAndTargetId(reporterId, request.targetType(), targetId)) {
            throw new BusinessException(ChatErrorCode.ALREADY_REPORTED);
        }
        // 시간당 횟수는 실제로 넣을 수 있을 때만 센다. 먼저 세면 404·409를 받는 동안에도 횟수가 깎여,
        // 신고할 수 있는 대상이 생겨도 한동안 429를 받는다 (InquiryService와 같은 이유).
        rateLimiter.checkUser(RATE_LIMIT_NAME, reporterId, rateLimits.report());
        return ReportResponse.from(reportRepository.save(report));
    }

    /**
     * 아직 처리하지 않은({@link ReportStatus#OPEN}) 신고 수. 관리자 대시보드의 "미처리 신고"가 {@code ChatFacade}로 읽는다
     * (specs/admin.md "대시보드").
     */
    @Transactional(readOnly = true)
    public long countOpen() {
        return reportRepository.countByStatus(ReportStatus.OPEN);
    }

    /** 없는 회원이면 404. 탈퇴한 회원은 행이 익명화로 남으므로 신고할 수 있다. */
    private void requireUser(Long userId) {
        if (!chatUserRepository.existsById(userId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND);
        }
    }

    /**
     * 그 메시지가 있는 섬의 멤버만 신고할 수 있다 (specs/admin.md "신고 대상은 저장되는 것만").
     *
     * <p>멤버가 아닐 때 <b>없는 메시지와 같은 404</b>를 주는 것이 핵심이다. 403으로 나누면 번호를 바꿔 가며 다른 섬에 그 메시지가 있는지
     * 알아낼 수 있고, 신고하면 원문이 관리자 화면으로 복사되므로 남의 섬 대화가 새어 나간다. 그래서 {@code requireMember}(403)가 아니라
     * {@code isMember}를 쓴다.
     */
    private void requireIslandMember(Long islandId, Long reporterId) {
        if (!islandFacade.isMember(islandId, reporterId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND);
        }
    }

    /** 자기 자신(또는 자기가 쓴 메시지)은 신고할 수 없다. 전용 코드를 만들지 않고 공통 400을 쓴다. */
    private static void requireNotSelf(boolean isSelf) {
        if (isSelf) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "자기 자신은 신고할 수 없습니다");
        }
    }
}
