package com.haruisland.admin.dto;

import java.util.List;

/** 조치 이력 목록, 최근 것부터. 다음 쪽은 마지막 항목의 id를 {@code before}로 넘겨 받는다. */
public record AdminActionListResponse(List<AdminActionResponse> items, boolean hasMore) {}
