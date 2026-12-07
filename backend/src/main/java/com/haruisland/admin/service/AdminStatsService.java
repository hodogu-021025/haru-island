package com.haruisland.admin.service;

import com.haruisland.admin.domain.InquiryStatus;
import com.haruisland.admin.dto.AdminStatsResponse;
import com.haruisland.admin.repository.AdminStatsQuery;
import com.haruisland.admin.repository.InquiryRepository;
import com.haruisland.ai.AiFacade;
import com.haruisland.common.time.AppTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 대시보드 통계 (specs/admin.md "대시보드"). 다른 기능의 숫자는 그 기능의 Facade로만 받는다.
 *
 * <p>접속자·섬·신고 수는 각 기능에 세는 방법이 생기면 여기서 그 Facade를 불러 채운다. 문의는 같은 admin 기능이라 바로 센다.
 */
@Service
@RequiredArgsConstructor
public class AdminStatsService {

    private final AdminStatsQuery statsQuery;
    private final InquiryRepository inquiryRepository;
    private final AiFacade aiFacade;
    private final AppTime appTime;

    @Transactional(readOnly = true)
    public AdminStatsResponse stats() {
        return new AdminStatsResponse(
                statsQuery.countMembers(),
                statsQuery.countSignupsSince(appTime.startOfDay(appTime.today())),
                null,
                null,
                null,
                inquiryRepository.countByStatus(InquiryStatus.OPEN),
                aiFacade.todayUsage());
    }
}
