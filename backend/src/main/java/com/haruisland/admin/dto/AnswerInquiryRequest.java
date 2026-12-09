package com.haruisland.admin.dto;

import com.haruisland.admin.domain.Inquiry;

/** 문의 답변. 여러 줄이어도 된다. */
public record AnswerInquiryRequest(
        @PlainText(max = Inquiry.CONTENT_MAX_LENGTH, message = "답변은 1~" + Inquiry.CONTENT_MAX_LENGTH + "자로 입력해 주세요")
        String answer) {}
