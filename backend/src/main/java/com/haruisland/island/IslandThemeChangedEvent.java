package com.haruisland.island;

/**
 * 섬장이 섬 테마를 바꿨다. 테마 변경과 같은 트랜잭션에서 발행한다.
 *
 * <p>받는 쪽은 {@code @TransactionalEventListener(phase = AFTER_COMMIT)}로 받는다 (CONVENTIONS.md "커밋 뒤에 실행할 일"). 예: 실시간
 * 기능은 그 섬의 presence 채널로 {@code THEME} 이벤트를 보낸다 (specs/shop.md "섬 테마 적용").
 *
 * <p>테마 이름을 함께 담는다. 커밋 뒤 받는 쪽이 DB를 다시 읽지 않고 그대로 보내면 된다 (섬 행을 잠그고 바꾸므로 같은 섬의 변경은 한 줄로
 * 커밋된다).
 *
 * @param islandId 테마가 바뀐 섬
 * @param themeItemId 새 테마 아이템. {@code null}이면 기본 테마
 * @param themeName 새 테마의 이름 (상점 테마 코드, 예: {@code sunset}. {@code ShopFacade.themeName}). {@code null}이면 기본 테마
 */
public record IslandThemeChangedEvent(Long islandId, Long themeItemId, String themeName) {}
