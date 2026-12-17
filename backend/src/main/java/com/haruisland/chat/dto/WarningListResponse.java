package com.haruisland.chat.dto;

import java.util.List;

/**
 * 내가 받은 경고 목록 (specs/admin.md {@code GET /api/me/warnings}).
 *
 * <p>목록은 배열을 그대로 주지 않고 {@code items}로 감싼다 (CONVENTIONS.md "꼭 지킬 것" 7번). 나중에 다음 쪽이 있는지 같은
 * 값을 옆에 더할 수 있다.
 */
public record WarningListResponse(List<WarningResponse> items) {}
