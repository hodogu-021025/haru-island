package com.haruisland.ai.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

/** AI 섬지기 에러 코드. 프론트는 둘 다 일반 일정 추가 화면으로 넘어간다 (specs/ai.md). */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum AiErrorCode implements ErrorCode {
    AI_PARSE_FAILED(HttpStatus.UNPROCESSABLE_ENTITY, "일정의 날짜나 시간을 알아듣지 못했어요"),
    AI_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "AI 섬지기가 지금 쉬고 있어요. 잠시 후 다시 시도해 주세요");

    private final HttpStatus status;
    private final String message;
}
