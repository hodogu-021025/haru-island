package com.haruisland.ai.dto;

import java.time.Instant;
import java.time.LocalDate;

/**
 * AI가 만든 일정 초안 (저장하지 않음). 사용자가 확인한 뒤 일반 일정 생성 API로 등록한다.
 *
 * <p>종일이면 {@code startDate}·{@code endDate}만, 아니면 {@code startAt}·{@code endAt}만 채운다. {@code endDate}는 일정에
 * 포함되지 않는 다음 날이다 (schedules 테이블과 같음).
 */
public record ScheduleDraftResponse(
        String title, boolean allDay, Instant startAt, Instant endAt, LocalDate startDate, LocalDate endDate) {

    public static ScheduleDraftResponse timed(String title, Instant startAt, Instant endAt) {
        return new ScheduleDraftResponse(title, false, startAt, endAt, null, null);
    }

    public static ScheduleDraftResponse allDay(String title, LocalDate startDate, LocalDate endDateExclusive) {
        return new ScheduleDraftResponse(title, true, null, null, startDate, endDateExclusive);
    }
}
