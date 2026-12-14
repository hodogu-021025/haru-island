package com.haruisland.chat.service;

import com.haruisland.admin.AdminFacade;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminErrorCode;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.auth.AuthFacade;
import com.haruisland.auth.domain.User;
import com.haruisland.chat.config.WarningProperties;
import com.haruisland.chat.domain.ChatMessage;
import com.haruisland.chat.domain.Report;
import com.haruisland.chat.domain.ReportResolveAction;
import com.haruisland.chat.domain.ReportStatus;
import com.haruisland.chat.dto.AdminReportListResponse;
import com.haruisland.chat.dto.AdminReportSummaryResponse;
import com.haruisland.chat.dto.ReportResolveRequest;
import com.haruisland.chat.dto.ReportResolveResponse;
import com.haruisland.chat.repository.ChatMessageRepository;
import com.haruisland.chat.repository.ChatUserRepository;
import com.haruisland.chat.repository.ReportRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.security.Role;
import com.haruisland.common.time.AppTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 신고 처리 (specs/admin.md "신고"). 사용자용 접수는 {@link ReportService}가 맡는다. */
@Service
@RequiredArgsConstructor
public class AdminReportService {

    private final ReportRepository reportRepository;
    private final ChatUserRepository chatUserRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final WarningService warningService;
    private final AuthFacade authFacade;
    private final AdminFacade adminFacade;
    private final WarningProperties warningProperties;
    private final AppTime appTime;

    /**
     * 신고 목록, 최근 것부터. {@code status}를 비우면 모든 상태.
     *
     * <p>명세의 "미처리 먼저"는 화면이 {@code status=OPEN}을 먼저 부르는 것으로 푼다. 상태로 먼저 정렬하면 id 순서가 깨져
     * 커서({@code before})로 다음 쪽을 집을 수 없기 때문이다. 인덱스도 {@code (status, id DESC)}로 그 모양이다.
     */
    @Transactional(readOnly = true)
    public AdminReportListResponse list(ReportStatus status, Long before, int size) {
        Limit limit = Limit.of(size + 1);
        List<Report> rows;
        if (status == null) {
            rows = before == null
                    ? reportRepository.findAllByOrderByIdDesc(limit)
                    : reportRepository.findByIdLessThanOrderByIdDesc(before, limit);
        } else {
            rows = before == null
                    ? reportRepository.findByStatusOrderByIdDesc(status, limit)
                    : reportRepository.findByStatusAndIdLessThanOrderByIdDesc(status, before, limit);
        }
        boolean hasMore = rows.size() > size;
        List<Report> page = hasMore ? rows.subList(0, size) : rows;
        Map<Long, User> users = usersOf(page);
        List<AdminReportSummaryResponse> items = page.stream()
                .map(report -> AdminReportSummaryResponse.of(
                        report, nameOf(users.get(report.getReporterId())), nameOf(users.get(report.getResolvedBy()))))
                .toList();
        return new AdminReportListResponse(items, hasMore);
    }

    /**
     * 신고를 처리한다 (specs/admin.md "처리: 기각 / 경고 / 정지").
     *
     * <p>신고 상태 바꾸기·경고 주기·정지·조치 이력을 <b>한 트랜잭션</b>에서 한다. 경고만 남고 신고는 미처리로 남는 식으로
     * 어긋나면 관리자가 같은 신고를 또 처리하게 된다.
     *
     * <p>기각은 대상에게 아무 일도 생기지 않으므로 관리자 보호도, 대상 찾기도 하지 않는다. 그래서 신고당한 메시지가 이미
     * 지워졌어도 기각은 할 수 있다.
     *
     * @throws BusinessException 없는 신고면 404, 이미 처리한 신고면 409, 대상이 관리자면 403,
     *     정지인데 기간이 없으면 400, 신고당한 메시지가 지워져 대상을 찾을 수 없으면 404, 대상이 탈퇴한 회원이면 409
     *     {@code MEMBER_WITHDRAWN}
     */
    @Transactional
    public ReportResolveResponse resolve(Long adminId, Long reportId, ReportResolveRequest request) {
        // 행을 잠그고 읽는다. 두 관리자가 동시에 누르면 나중 요청은 앞의 처리가 커밋될 때까지 여기서 기다렸다가
        // 처리된 상태를 읽고 아래에서 409로 끝난다. 잠그지 않으면 둘 다 OPEN을 보고 경고가 두 번 쌓인다.
        Report report = reportRepository
                .findByIdForUpdate(reportId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        if (!report.isOpen()) {
            throw new BusinessException(CommonErrorCode.CONFLICT);
        }

        ReportResolveAction action = request.action();
        Instant now = appTime.now();
        boolean autoSuspended = false;
        Long targetUserId = null;

        if (action.touchesUser()) {
            User target = targetUserOf(report);
            requireNotAdmin(target);
            targetUserId = target.getId();
            if (action == ReportResolveAction.WARN) {
                autoSuspended = warningService.give(targetUserId, reportId, request.reason());
            } else {
                authFacade.suspend(targetUserId, now.plus(Duration.ofDays(suspendDaysOf(request))));
            }
        }

        report.resolve(adminId, action.result(), now);
        recordActions(adminId, action, reportId, targetUserId, autoSuspended, request.reason());
        return new ReportResolveResponse(action.result(), autoSuspended);
    }

    /**
     * 조치를 받을 회원. 회원 신고는 대상이 곧 그 회원이고, 메시지 신고는 그 메시지를 쓴 사람이다.
     *
     * <p>메시지가 이미 지워졌으면(섬이 사라지면 그 섬 대화도 지워진다) 줄 사람을 찾을 수 없어 404다. 신고에는 원문만 복사해
     * 두고 작성자는 복사해 두지 않기 때문이다. 이때도 기각은 할 수 있다.
     *
     * <p>회원 행을 <b>잠그고</b> 읽는다. 같은 회원에 대한 경고와 정지를 한 줄로 세워, 경고 수와 지금의 정지 기한을 다른
     * 요청이 끝난 뒤의 값으로 보게 한다 ({@link WarningService#give}). 메시지 신고는 보낸 사람의 번호만 꺼내 그 번호로
     * 잠그고 읽는다 (잠그기 전에 읽어 둔 회원을 쓰면 기다리는 동안 바뀐 값을 보지 못한다).
     */
    private User targetUserOf(Report report) {
        Long userId = switch (report.getTargetType()) {
            case USER -> report.getTargetId();
            case CHAT_MESSAGE -> {
                ChatMessage message = chatMessageRepository
                        .findById(report.getTargetId())
                        .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
                yield message.getSender().getId();
            }
        };
        return chatUserRepository
                .findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    /** 관리자 계정은 경고·정지할 수 없다 (specs/admin.md "관리자 보호"). 자기 자신도 관리자라 함께 막힌다. */
    private static void requireNotAdmin(User target) {
        if (target.getRole() == Role.ADMIN) {
            throw new BusinessException(AdminErrorCode.ADMIN_TARGET_FORBIDDEN);
        }
    }

    /** 정지 기간은 요청에 담겨 와야 한다. 두 칸을 함께 봐야 해서 DTO 어노테이션으로는 볼 수 없다. */
    private static int suspendDaysOf(ReportResolveRequest request) {
        if (request.suspendDays() == null) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        }
        return request.suspendDays();
    }

    /**
     * 조치 이력을 남긴다 (specs/admin.md "조치 이력").
     *
     * <p>기각은 신고를, 경고·정지는 그 회원을 가리킨다. 관리자 회원 상세에서 "이 회원에게 한 조치"로 찾을 수 있어야 하기
     * 때문이다. 경고가 자동 정지까지 갔으면 정지도 따로 남긴다 — 이력에 없으면 왜 정지됐는지 알 수 없다.
     */
    private void recordActions(
            Long adminId,
            ReportResolveAction action,
            Long reportId,
            Long targetUserId,
            boolean autoSuspended,
            String reason) {
        switch (action) {
            case DISMISS ->
                adminFacade.recordAction(
                        adminId, AdminActionType.REPORT_DISMISS, AdminTargetType.REPORT, reportId, reason);
            case WARN -> {
                adminFacade.recordAction(adminId, AdminActionType.WARN, AdminTargetType.USER, targetUserId, reason);
                if (autoSuspended) {
                    adminFacade.recordAction(
                            adminId,
                            AdminActionType.SUSPEND,
                            AdminTargetType.USER,
                            targetUserId,
                            "경고 " + warningProperties.suspendAfter() + "회 누적으로 자동 정지");
                }
            }
            case SUSPEND ->
                adminFacade.recordAction(adminId, AdminActionType.SUSPEND, AdminTargetType.USER, targetUserId, reason);
        }
    }

    /** 이 쪽에 나오는 신고자와 처리한 관리자를 한 번에 읽는다 (행마다 조회하지 않게). */
    private Map<Long, User> usersOf(List<Report> page) {
        Set<Long> ids = page.stream()
                .flatMap(report -> Stream.of(report.getReporterId(), report.getResolvedBy()))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return chatUserRepository.findAllByIdIn(ids).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private static String nameOf(User user) {
        return user == null ? null : user.displayName();
    }
}
