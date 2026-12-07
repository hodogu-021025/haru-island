package com.haruisland.admin.dto;

import com.haruisland.admin.domain.Inquiry;
import com.haruisland.admin.domain.InquiryCategory;
import jakarta.validation.constraints.NotNull;

/** 문의 쓰기. 제목은 한 줄, 내용은 여러 줄이어도 된다. */
public record CreateInquiryRequest(
        @NotNull InquiryCategory category,

        @InquiryText(
                max = Inquiry.TITLE_MAX_LENGTH,
                singleLine = true,
                message = "제목은 줄바꿈 없이 1~" + Inquiry.TITLE_MAX_LENGTH + "자로 입력해 주세요")
        String title,

        @InquiryText(max = Inquiry.CONTENT_MAX_LENGTH, message = "내용은 1~" + Inquiry.CONTENT_MAX_LENGTH + "자로 입력해 주세요")
        String content) {}
