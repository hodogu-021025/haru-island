package com.haruisland.calendar;

import java.time.Instant;
import java.time.LocalDate;

/**
 * {@link CalendarFacade}가 다른 기능에 돌려주는 일정. 시간 일정은 시각 쌍, 종일 일정은 날짜 쌍만 있고 끝은 포함하지 않는다.
 *
 * <p>작성자 정보는 담지 않는다. AI 섬지기처럼 일정 내용을 밖(LLM)으로 보내는 기능이 회원 정보까지 넘기지 않게 하기 위해서다.
 */
public record ScheduleSummary(
        Long id,
        String title,
        boolean allDay,
        Instant startAt,
        Instant endAt,
        LocalDate startDate,
        LocalDate endDate) {}
