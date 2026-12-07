package com.haruisland.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 일정 조회 질문. 초안 요청과 같은 길이 제한을 둔다. 서버는 이 텍스트를 저장하거나 로그에 남기지 않는다. */
public record ScheduleQueryRequest(
        @NotBlank @Size(max = ScheduleDraftRequest.MAX_TEXT_LENGTH)
        String text) {}
