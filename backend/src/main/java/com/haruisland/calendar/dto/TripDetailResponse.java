package com.haruisland.calendar.dto;

import java.time.LocalDate;
import java.util.List;

/** 여행과 날짜별 장소. {@code days}는 첫째 날부터 마지막 날까지 빠짐없이 있고, 장소가 없는 날은 {@code places}가 비어 있다. */
public record TripDetailResponse(TripResponse trip, List<Day> days) {

    /**
     * @param dayNumber 몇째 날 (1부터)
     * @param date 그 날의 날짜 (여행 시작일 + dayNumber - 1)
     * @param places 그 날의 장소, 순서대로
     */
    public record Day(int dayNumber, LocalDate date, List<TripPlaceResponse> places) {}
}
