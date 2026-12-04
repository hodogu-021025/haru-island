package com.haruisland.island.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum IslandErrorCode implements ErrorCode {
    NOT_ISLAND_MEMBER(HttpStatus.FORBIDDEN, "이 섬의 멤버가 아닙니다");

    private final HttpStatus status;
    private final String message;
}
