/**
 * 섬 테마: 하늘·바다·조명 색 묶음 (specs/shop.md "섬 테마").
 *
 * 테마 이름은 상점 아이템의 테마 코드(items.asset_key)와 같아야 한다. 이름을 바꾸거나 테마를 더하면 상점 시드
 * (backend/src/main/resources/db/migration의 insert_shop_products)도 함께 고친다.
 *
 * 풀·나무 색은 바꾸지 않는다. 조명 색이 바뀌면 그 색도 따라 분위기가 바뀐다.
 * 해(directionalLight)의 위치도 바꾸지 않는다: 위치를 바꾸면 그림자 범위와 보정값을 테마마다 다시 맞춰야 한다.
 */
export interface IslandTheme {
  /** 하늘(배경)과 안개 색. 안개를 하늘과 같은 색으로 두어 먼 바다가 하늘에 녹아들게 한다. */
  sky: string
  /** 바다 색 */
  sea: string
  /** 사방에서 고르게 비추는 빛. 위(하늘 쪽)와 아래(땅 쪽) 색, 세기 */
  ambient: { sky: string; ground: string; intensity: number }
  /** 그림자를 만드는 빛(해, 밤에는 달). 색과 세기 */
  sun: { color: string; intensity: number }
}

/** 테마를 적용하지 않은 섬 (서버의 테마가 null). */
export const DEFAULT_THEME: IslandTheme = {
  sky: '#9fdcf7',
  sea: '#4fb3d9',
  ambient: { sky: '#ffffff', ground: '#6b8f4e', intensity: 1.2 },
  sun: { color: '#ffffff', intensity: 2.4 },
}

/** 상점에서 파는 테마. 키가 테마 이름(items.asset_key)이다. */
export const ISLAND_THEMES = {
  /** 노을: 주황빛 하늘과 따뜻한 햇빛, 노을을 비춘 바다 */
  sunset: {
    sky: '#f7c39a',
    sea: '#c98a86',
    ambient: { sky: '#ffd6b8', ground: '#7a6a4a', intensity: 1.05 },
    sun: { color: '#ffb36b', intensity: 2.6 },
  },
  /** 밤바다: 남색 하늘과 푸른 달빛. 아바타와 게시판을 알아볼 수 있을 만큼은 밝게 둔다 */
  night: {
    sky: '#1d2b4f',
    sea: '#22426b',
    ambient: { sky: '#8fa6f0', ground: '#1f2944', intensity: 0.75 },
    sun: { color: '#c3d4ff', intensity: 1.3 },
  },
} as const satisfies Record<string, IslandTheme>

export type IslandThemeName = keyof typeof ISLAND_THEMES

/**
 * 서버가 준 테마 이름으로 색 묶음을 고른다. null(테마 없음)이나 이 화면이 모르는 이름이면 기본으로 그린다:
 * 서버에 새 테마가 생겼는데 이 화면이 더 오래된 배포일 수 있다 (모르는 캐릭터를 기본 캐릭터로 그리는 것과 같음, specs/world.md).
 */
export function resolveIslandTheme(name: string | null | undefined): IslandTheme {
  return name && Object.hasOwn(ISLAND_THEMES, name)
    ? ISLAND_THEMES[name as IslandThemeName]
    : DEFAULT_THEME
}
