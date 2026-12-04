package com.haruisland.calendar;

import com.haruisland.calendar.service.ScheduleService;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 다른 기능이 캘린더 기능을 쓸 때 부르는 유일한 입구. */
@Component
@RequiredArgsConstructor
public class CalendarFacade {

    private final ScheduleService scheduleService;

    /**
     * 기간과 겹치는 섬 일정을 시작 순으로 준다. 일정 조회 API({@code GET .../schedules})와 같은 조회다.
     *
     * <p><b>섬 멤버 확인을 하지 않는다.</b> 부르는 쪽이 요청 경로의 {@code islandId}로 {@code IslandFacade.requireMember}를 먼저 부른다.
     * AI 섬지기의 일정 조회 툴처럼 LLM이 섬을 고르게 하면 안 된다.
     *
     * @param from 시작 날짜 (포함)
     * @param to 끝 날짜 (포함하지 않음). {@code from}보다 늦고 최대 62일. 어기면 {@code 400 INVALID_INPUT}
     */
    public List<ScheduleSummary> findSchedules(Long islandId, LocalDate from, LocalDate to) {
        return scheduleService.summaries(islandId, from, to);
    }
}
