package com.haruisland.chat.dto;

import jakarta.validation.constraints.NotBlank;

/** 금칙어 등록 요청 ({@code POST /api/admin/banned-words}). 등록한 관리자는 로그인 정보에서 알아내므로 말만 받는다. */
public record BannedWordCreateRequest(
        @NotBlank(message = "금칙어를 입력해 주세요") @BannedWordText String word) {}
