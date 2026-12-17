package com.haruisland.chat;

import com.haruisland.chat.service.BannedWordFilter;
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
    private final BannedWordFilter bannedWordFilter;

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

    /**
     * 글에 금칙어가 들어 있는지 (specs/admin.md "금칙어"). 대소문자를 구분하지 않고, 낱말 안에 끼어 있어도 찾는다. 금칙어 목록은 메모리에 있어 DB를 읽지
     * 않는다 (서버가 뜬 뒤 처음 한 번만 읽는다).
     *
     * <p>예: 가입할 때 닉네임에 금칙어가 있으면 {@code 400 INVALID_INPUT}으로 거부한다. 채팅은 가려서 내보내지만 닉네임은 가릴 수 없어 받지 않는다.
     *
     * @param text 확인할 글. null이 아니어야 한다
     */
    public boolean containsBannedWord(String text) {
        return bannedWordFilter.contains(text);
    }
}
