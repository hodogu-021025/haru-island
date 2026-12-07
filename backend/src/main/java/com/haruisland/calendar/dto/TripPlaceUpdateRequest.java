package com.haruisland.calendar.dto;

import com.haruisland.calendar.domain.TripPlace;
import jakarta.validation.constraints.Min;

/**
 * 장소 고치기. 보낸 값만 바꾼다 ({@code null}이거나 빠진 값은 그대로).
 *
 * @param dayNumber 다른 날로 옮길 때. 옮긴 날의 맨 뒤에 담긴다
 * @param memo 메모. 빈 문자열을 보내면 메모를 지운다
 */
public record TripPlaceUpdateRequest(
        @Min(value = 1, message = "몇째 날은 1부터입니다") Integer dayNumber,

        @TrimmedLength(max = TripPlace.MEMO_MAX_LENGTH, message = "메모는 100자 이하여야 합니다")
        String memo) {}
