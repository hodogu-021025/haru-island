package com.haruisland.ai.dto;

import com.haruisland.calendar.ScheduleSummary;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 일정 조회 답.
 *
 * <p>{@code answer}는 LLM이 쓴 글이라 틀릴 수 있다. 그래서 서버가 실제로 조회한 {@code schedules}를 함께 준다. 프론트는 {@code answer}를
 * 일반 텍스트로만 보여 준다 (HTML·마크다운으로 그리지 않음).
 *
 * @param from 조회한 기간의 첫날 (포함)
 * @param to 조회한 기간의 끝 (포함하지 않음). 일정 조회 API({@code GET .../schedules})의 {@code to}와 같다
 * @param schedules 기간과 겹치는 일정, 시작 순으로 최대 50개
 * @param total 기간 안의 전체 일정 수. 50개를 넘으면 {@code schedules}보다 크다
 */
public record ScheduleQueryResponse(String answer, LocalDate from, LocalDate to, List<Item> schedules, int total) {

    /** 일정 하나. 제목, 시각, 종일 여부만 담는다 (작성자 정보는 넣지 않음). 종일 일정의 {@code endDate}는 포함하지 않는 다음 날이다. */
    public record Item(
            Long id,
            String title,
            boolean allDay,
            Instant startAt,
            Instant endAt,
            LocalDate startDate,
            LocalDate endDate) {

        public static Item from(ScheduleSummary summary) {
            return new Item(
                    summary.id(),
                    summary.title(),
                    summary.allDay(),
                    summary.startAt(),
                    summary.endAt(),
                    summary.startDate(),
                    summary.endDate());
        }
    }
}
