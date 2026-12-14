package com.haruisland.admin.service;

import com.haruisland.admin.dto.AdminStatsResponse;
import com.haruisland.admin.repository.AdminStatsQuery;
import com.haruisland.ai.AiFacade;
import com.haruisland.chat.ChatFacade;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.IslandFacade;
import com.haruisland.world.WorldFacade;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 대시보드 통계 (specs/admin.md "대시보드"). 다른 기능의 숫자는 그 기능의 Facade로만 받는다.
 *
 * <p>섬 수는 섬 기능의 Facade로, 오늘 접속자는 실시간 연결 기능의 Facade로, 미처리 신고는 채팅·신고 기능의 Facade로, 미처리 문의는
 * 같은 관리자 기능의 문의 서비스로 센다.
 */
@Service
@RequiredArgsConstructor
public class AdminStatsService {

    private final AdminStatsQuery statsQuery;
    private final AiFacade aiFacade;
    private final ChatFacade chatFacade;
    private final IslandFacade islandFacade;
    private final WorldFacade worldFacade;
    private final InquiryService inquiryService;
    private final AppTime appTime;

    @Transactional(readOnly = true)
    public AdminStatsResponse stats() {
        return new AdminStatsResponse(
                statsQuery.countMembers(),
                statsQuery.countSignupsSince(appTime.startOfDay(appTime.today())),
                worldFacade.countTodayVisitors(),
                islandFacade.countIslands(),
                chatFacade.countOpenReports(),
                inquiryService.countOpen(),
                aiFacade.todayUsage());
    }
}
