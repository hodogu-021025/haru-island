package com.haruisland.ai.dto;

import com.haruisland.common.validation.NotBlankText;
import jakarta.validation.constraints.Size;

/** 일정 조회 질문. 초안 요청과 같은 길이 제한을 둔다. 서버는 이 텍스트를 저장하거나 로그에 남기지 않는다. */
public record ScheduleQueryRequest(
        @NotBlankText(message = "질문을 입력해 주세요")
        @Size(
                max = ScheduleDraftRequest.MAX_TEXT_LENGTH,
                message = "질문은 " + ScheduleDraftRequest.MAX_TEXT_LENGTH + "자 이하여야 합니다")
        String text) {}
