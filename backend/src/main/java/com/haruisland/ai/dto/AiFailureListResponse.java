package com.haruisland.ai.dto;

import java.util.List;

/** 실패 기록 목록. 다음 쪽은 마지막 항목의 id를 {@code before}로 넘겨 받는다. */
public record AiFailureListResponse(List<AiFailureResponse> items, boolean hasMore) {}
