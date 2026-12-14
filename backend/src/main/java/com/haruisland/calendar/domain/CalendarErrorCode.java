package com.haruisland.calendar.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum CalendarErrorCode implements ErrorCode {
    SCHEDULE_FORBIDDEN(HttpStatus.FORBIDDEN, "이 일정을 고치거나 지울 권한이 없습니다"),
    TRIP_FORBIDDEN(HttpStatus.FORBIDDEN, "이 여행을 고치거나 지울 권한이 없습니다"),
    TRIP_PLACE_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "장소는 여행당 100곳까지 담을 수 있습니다"),
    TRIP_DAY_NOT_EMPTY(HttpStatus.CONFLICT, "그 날의 장소를 먼저 옮기거나 지워 주세요");

    private final HttpStatus status;
    private final String message;
}
