package com.haruisland.admin.dto;

import com.haruisland.admin.domain.Notice;
import jakarta.validation.constraints.NotNull;

/** 공지 쓰기·고치기. 고치기는 세 값을 모두 덮어쓴다. 제목은 한 줄, 내용은 여러 줄이어도 된다. */
public record NoticeRequest(
        @PlainText(
                max = Notice.TITLE_MAX_LENGTH,
                singleLine = true,
                message = "제목은 줄바꿈 없이 1~" + Notice.TITLE_MAX_LENGTH + "자로 입력해 주세요")
        String title,

        @PlainText(max = Notice.CONTENT_MAX_LENGTH, message = "내용은 1~" + Notice.CONTENT_MAX_LENGTH + "자로 입력해 주세요")
        String content,

        @NotNull(message = "고정 여부를 골라 주세요") Boolean pinned) {}
