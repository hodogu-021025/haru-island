package com.haruisland.chat.dto;

import java.util.List;

/**
 * 내가 받은 경고 목록 (specs/admin.md {@code GET /api/me/warnings}).
 *
 * <p>목록은 배열을 그대로 주지 않고 {@code items}로 감싼다 (CONVENTIONS.md "꼭 지킬 것" 7번). 나중에 다음 쪽이 있는지 같은
 * 값을 옆에 더할 수 있다.
 *
 * <p>자동 정지 기준을 함께 준다. "받은 경고" 창이 "3번이 되면 7일 정지"를 알릴 때 쓴다. 기준은 서버 설정({@code
 * app.warning})이라, 화면에 숫자를 적어 두면 설정을 바꿀 때 어긋난다.
 *
 * @param items 경고, 최근 것부터
 * @param suspendAfter 경고가 이 수에 닿으면 자동으로 정지한다 ({@code app.warning.suspend-after})
 * @param suspendDays 자동 정지 기간(일). {@code app.warning.suspend-for}를 일로 바꾼 값이고, 하루가 안 되는 나머지는 버린다
 */
public record WarningListResponse(List<WarningResponse> items, int suspendAfter, long suspendDays) {}
