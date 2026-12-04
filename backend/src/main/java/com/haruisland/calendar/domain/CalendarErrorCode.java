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
    SCHEDULE_FORBIDDEN(HttpStatus.FORBIDDEN, "이 일정을 고치거나 지울 권한이 없습니다");

    private final HttpStatus status;
    private final String message;
}
