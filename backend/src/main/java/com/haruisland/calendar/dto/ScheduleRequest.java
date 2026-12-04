package com.haruisland.calendar.dto;

import com.haruisland.calendar.domain.Schedule;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 일정 추가·수정 요청. 수정도 모든 값을 다시 보낸다.
 *
 * <p>시간 일정({@code allDay=false})은 {@code startAt}·{@code endAt}만, 종일 일정({@code allDay=true})은 {@code startDate}·{@code
 * endDate}만 보낸다. 끝은 포함하지 않는다. 쌍이 맞지 않으면 서비스가 {@code 400 INVALID_INPUT}으로 거부한다.
 */
public record ScheduleRequest(
        @NotBlank @Size(max = Schedule.TITLE_MAX_LENGTH) String title,
        @NotNull Boolean allDay,
        Instant startAt,
        Instant endAt,
        LocalDate startDate,
        LocalDate endDate) {}
