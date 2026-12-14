package com.haruisland.chat.dto;

import java.util.List;

/** 금칙어 목록, 단어 순. 목록은 배열을 그대로 주지 않고 items로 감싼다. */
public record BannedWordListResponse(List<BannedWordResponse> items) {}
