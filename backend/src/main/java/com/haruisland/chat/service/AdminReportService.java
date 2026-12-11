package com.haruisland.chat.service;

import com.haruisland.auth.domain.User;
import com.haruisland.chat.domain.Report;
import com.haruisland.chat.domain.ReportStatus;
import com.haruisland.chat.dto.AdminReportListResponse;
import com.haruisland.chat.dto.AdminReportSummaryResponse;
import com.haruisland.chat.repository.ChatUserRepository;
import com.haruisland.chat.repository.ReportRepository;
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
