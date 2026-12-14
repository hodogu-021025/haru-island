package com.haruisland.chat;

import com.haruisland.chat.service.ReportService;
import com.haruisland.chat.service.WarningService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 다른 기능이 채팅·신고·경고 기능을 쓸 때 부르는 유일한 입구. */
@Component
@RequiredArgsConstructor
public class ChatFacade {

    private final ReportService reportService;
    private final WarningService warningService;

    /**
     * 아직 처리하지 않은 신고 수 (specs/admin.md "대시보드 숫자"). 섬을 가리지 않고 전체를 센다.
     *
     * <p>예: 관리자 대시보드의 "미처리 신고".
     */
    public long countOpenReports() {
        return reportService.countOpen();
    }

    /**
     * 그 회원이 받은 경고 수 (specs/admin.md "회원 상세"). 확인했는지와 상관없이 전부 세고, 경고가 없거나 없는 회원이면 0이다.
     *
     * <p>예: 관리자 회원 상세의 "받은 경고".
     */
    public long countWarnings(Long userId) {
        return warningService.countOf(userId);
    }
}
