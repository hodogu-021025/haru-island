package com.haruisland.ai.dto;

import com.haruisland.common.validation.NotBlankText;
import jakarta.validation.constraints.Size;

/** 일정 초안 요청. 브라우저가 음성을 글자로 바꾼 뒤 사용자가 고친 텍스트. 서버는 이 텍스트를 저장하거나 로그에 남기지 않는다. */
public record ScheduleDraftRequest(
        @NotBlankText(message = "일정 내용을 입력해 주세요")
        @Size(
                max = ScheduleDraftRequest.MAX_TEXT_LENGTH,
                message = "일정 내용은 " + ScheduleDraftRequest.MAX_TEXT_LENGTH + "자 이하여야 합니다")
        String text) {

    /** 입력 길이 제한. 프론트의 MAX_INPUT_LENGTH와 같다. */
    public static final int MAX_TEXT_LENGTH = 200;
}
