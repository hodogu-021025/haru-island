package com.haruisland.calendar.dto;

import com.haruisland.calendar.domain.Trip;
import com.haruisland.common.validation.NotBlankText;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/**
 * 여행 만들기·고치기. 고칠 때도 모든 값을 다시 보낸다. {@code endDate}는 포함하지 않는다 (12월 5일~6일은 {@code 12-05}~{@code 12-07}).
 * 기간 규칙(끝이 시작보다 늦고 30일 이하)은 서비스가 확인한다.
 */
public record TripRequest(
        @NotBlankText(message = "여행 이름을 입력해 주세요")
        @TrimmedLength(max = Trip.TITLE_MAX_LENGTH, message = "여행 이름은 50자 이하여야 합니다")
        String title,

        @NotNull(message = "시작 날짜를 골라 주세요") LocalDate startDate,
        @NotNull(message = "끝 날짜를 골라 주세요") LocalDate endDate) {}
