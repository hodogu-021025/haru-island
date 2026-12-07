package com.haruisland.island;

/**
 * 섬장이 섬 테마를 바꿨다. 테마 변경과 같은 트랜잭션에서 발행한다.
 *
 * <p>받는 쪽은 {@code @TransactionalEventListener(phase = AFTER_COMMIT)}로 받는다 (CONVENTIONS.md "커밋 뒤에 실행할 일"). 예: 실시간
 * 기능은 그 섬의 presence 채널로 {@code THEME} 이벤트를 보낸다 (specs/shop.md "섬 테마 적용").
 *
 * @param islandId 테마가 바뀐 섬
 * @param themeItemId 새 테마 아이템. {@code null}이면 기본 테마
 */
public record IslandThemeChangedEvent(Long islandId, Long themeItemId) {}
