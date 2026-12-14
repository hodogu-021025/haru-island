package com.haruisland.calendar.dto;

import com.haruisland.calendar.domain.Trip;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 그 날의 순서 바꾸기. 그 날의 장소 id를 바꾼 순서대로 <b>전부</b> 보낸다. 지금 그 날의 장소와 다르면 {@code 409 CONFLICT}. */
public record TripDayOrderRequest(
        @NotNull(message = "장소 순서가 없습니다") @Size(max = Trip.MAX_PLACES, message = "장소는 여행당 100곳까지입니다")
        List<@NotNull(message = "장소 번호가 비었습니다") Long> placeIds) {}
