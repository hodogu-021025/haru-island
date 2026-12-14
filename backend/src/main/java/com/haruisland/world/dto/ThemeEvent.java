package com.haruisland.world.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.haruisland.world.domain.PresenceType;

/**
 * {@code /topic/island/{islandId}/presence}로 보내는 섬 테마 바뀜 알림. 사람과 상관없는 알림이라 {@code userId}가 없다.
 *
 * <p>예: {@code { "type": "THEME", "theme": "sunset" }}, 기본 테마로 돌아가면 {@code { "type": "THEME", "theme": null }}
 *
 * @param theme 새 테마의 이름 (상점 테마 코드). null이면 기본 테마이며, 빠지지 않고 {@code null}로 보낸다
 */
public record ThemeEvent(
        PresenceType type,
        @JsonInclude(JsonInclude.Include.ALWAYS) String theme) {

    public static ThemeEvent of(String theme) {
        return new ThemeEvent(PresenceType.THEME, theme);
    }
}
