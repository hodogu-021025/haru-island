package com.haruisland.calendar.dto;

import com.haruisland.common.validation.NotBlankText;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 일정 추가·수정 요청. 수정도 모든 값을 다시 보낸다.
 *
 * <p>시간 일정({@code allDay=false})은 {@code startAt}·{@code endAt}만, 종일 일정({@code allDay=true})은 {@code startDate}·{@code
 * endDate}만 보낸다. 끝은 포함하지 않는다. 쌍이 맞지 않으면 서비스가 {@code 400 INVALID_INPUT}으로 거부한다.
 */
public record ScheduleRequest(
        @NotBlankText(message = "일정 제목을 입력해 주세요") @ScheduleTitle
        String title,

        @NotNull(message = "하루 종일 여부를 골라 주세요") Boolean allDay,
        Instant startAt,
        Instant endAt,
        LocalDate startDate,
        LocalDate endDate) {}
