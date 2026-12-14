import { MODEL_SCALE, type ModelName } from '../assets'

/** 땅 블록 한 칸의 너비 (m). 큰 블록(원래 2.08)을 2m 격자에 놓고 2배로 키운다. 겹치는 0.08은 블록 가장자리의 턱이다. */
export const TILE_SIZE = 2 * MODEL_SCALE

/** 땅 블록의 높이 (m). 블록 윗면이 y = 0이 되도록 이만큼 내려 놓는다. */
export const TILE_HEIGHT = 1 * MODEL_SCALE

/**
 * 섬의 땅 칸 (격자 좌표). 가운데가 (0, 0)이고, 칸 (i, j)의 중심은 (i × TILE_SIZE, j × TILE_SIZE)다.
 * 7×7에서 네 귀퉁이를 깎아 둥근 섬 모양을 만든다.
 */
const ISLAND_RADIUS = 3

function buildIslandTiles(radius: number) {
  const tiles: [number, number][] = []
  for (let i = -radius; i <= radius; i++) {
    for (let j = -radius; j <= radius; j++) {
      const corner = Math.abs(i) === radius && Math.abs(j) === radius
      if (!corner) tiles.push([i, j])
    }
  }
  return tiles
}

function toTileKeys(tiles: readonly [number, number][]) {
  return new Set(tiles.map(([i, j]) => `${i},${j}`))
}

function findInnerCorners(tiles: readonly [number, number][], keys: ReadonlySet<string>) {
  return tiles
    .filter(
      ([i, j]) =>
        keys.has(`${i + 1},${j}`) && keys.has(`${i},${j + 1}`) && keys.has(`${i + 1},${j + 1}`),
    )
    .map(([i, j]): [number, number] => [(i + 0.5) * TILE_SIZE, (j + 0.5) * TILE_SIZE])
}

// 아래 PURE 표시는 쓰이지 않으면 지워도 되는 계산이라고 번들러에 알린다. 개발 화면에서만 쓰는 동안 운영 빌드에서 빠진다.
export const ISLAND_TILES: readonly [number, number][] =
  /* @__PURE__ */ buildIslandTiles(ISLAND_RADIUS)

const tileKeys = /* @__PURE__ */ toTileKeys(ISLAND_TILES)

/**
 * 네 칸이 만나는 꼭짓점 (m). 블록 윗면은 모서리가 깎여 있어서, 네 블록이 만나는 곳에 별 모양 구멍이 생긴다. 이 자리에 풀색 판을 깔아
 * 메운다. 바깥 가장자리의 꼭짓점은 빼서 판이 섬 밖으로 튀어나오지 않게 한다.
 */
export const INNER_CORNERS: readonly [number, number][] = /* @__PURE__ */ findInnerCorners(
  ISLAND_TILES,
  tileKeys,
)

/** 블록 윗면의 풀색 (colormap.png에서 윗면이 쓰는 칸의 색). */
export const GRASS_TOP_COLOR = '#5ac487'

function isTileAt(x: number, z: number) {
  return tileKeys.has(`${Math.round(x / TILE_SIZE)},${Math.round(z / TILE_SIZE)}`)
}

/** 아바타가 땅 끝에 발을 걸치지 않도록 가장자리에서 띄우는 거리 (m). */
const EDGE_MARGIN = 0.4

/** (x, z)에 아바타가 설 수 있는지. 아바타 둘레(EDGE_MARGIN)가 모두 땅 위여야 한다. */
export function canStandAt(x: number, z: number) {
  return (
    isTileAt(x - EDGE_MARGIN, z - EDGE_MARGIN) &&
    isTileAt(x + EDGE_MARGIN, z - EDGE_MARGIN) &&
    isTileAt(x - EDGE_MARGIN, z + EDGE_MARGIN) &&
    isTileAt(x + EDGE_MARGIN, z + EDGE_MARGIN)
  )
}

export interface PropPlacement {
  model: ModelName
  /** 땅 위의 위치 (m). */
  x: number
  z: number
  /** y축 회전 (라디안). */
  rotation?: number
}

/**
 * 캘린더 게시판 (specs/calendar.md: 섬 중앙의 게시판). 섬 가운데(0, 0)에서 화면 위쪽(-z)으로 조금 떨어진 곳에
 * 카메라 쪽(+z)을 보고 선다. 아직 충돌이 없어서 아바타가 통과한다.
 */
export const NOTICE_BOARD = { x: 0, z: -4 } as const

/**
 * 게시판 센서: 게시판 앞(+z)의 이 점에서 ENTER_RADIUS 안에 들어오면 `[F] 캘린더 열기`를 띄운다. 나갈 때는 LEAVE_RADIUS를 넘어야
 * 닫아서, 경계에 서 있을 때 안내가 깜빡이지 않게 한다.
 */
export const NOTICE_BOARD_SENSOR = {
  x: NOTICE_BOARD.x,
  z: NOTICE_BOARD.z + 1,
  enterRadius: 2,
  leaveRadius: 2.4,
} as const

/**
 * AI 섬지기의 산책 경로 (specs/ai.md "섬지기 NPC"). 게시판 왼쪽(화면 왼쪽, -x)을 도는 고리이고, 마지막 점에서 첫 점으로 돌아온다.
 * 나무·꽃·풀과 처음 서는 자리(SPAWN_POINTS)에서 1m 넘게 떨어지게 찍었다. 섬지기는 충돌이 없어 아바타와 겹쳐도 지나간다.
 */
export const KEEPER_PATH: readonly { x: number; z: number }[] = [
  { x: -3, z: -5 },
  { x: -7, z: -5 },
  { x: -7, z: -1 },
  { x: -4.5, z: -0.5 },
]

/** 섬지기 센서: 섬지기를 따라다니며, 이 반지름 안에 들어오면 `[F] 섬지기와 대화`를 띄운다 (나가는 기준은 NOTICE_BOARD_SENSOR와 같은 방식). */
export const KEEPER_SENSOR = { enterRadius: 1.8, leaveRadius: 2.2 } as const

/** 처음 서는 자리가 섬 가운데에서 떨어진 거리 (m). */
const SPAWN_RADIUS = 3

/**
 * 섬에 들어올 때 서는 자리. 섬 인원 상한(6명)만큼 있고, 가운데에서 SPAWN_RADIUS만큼 떨어져 게시판 반대쪽(+z)과 양옆에 둘러선다.
 * 모두 가운데(0, 0)에 서면 아바타가 겹쳐서 한 명처럼 보인다. 게시판 센서 밖이라 들어오자마자 `[F] 캘린더 열기`가 뜨지 않는다.
 * 각도는 +x에서 +z 쪽으로 잰다. 카메라가 +z 쪽에서 보므로, 앞 순서(섬장, 첫 섬원)부터 카메라 앞에서 좌우로 나란히 서게
 * 60°·120°를 먼저 두고 바깥쪽(20°·160°, -20°·200°)으로 넓혀 간다.
 */
export const SPAWN_POINTS: readonly { x: number; z: number }[] = [60, 120, 20, 160, -20, 200].map(
  (degrees) => {
    const radians = (degrees * Math.PI) / 180
    return { x: SPAWN_RADIUS * Math.cos(radians), z: SPAWN_RADIUS * Math.sin(radians) }
  },
)

/**
 * 소품 배치. 아직 충돌이 없어서 아바타가 소품을 통과한다 (충돌은 다음 단계에서 @react-three/rapier로 붙인다).
 * 아바타가 처음 서는 자리(SPAWN_POINTS)가 있는 가운데 근처는 비워 둔다.
 */
export const PROPS: readonly PropPlacement[] = [
  { model: 'tree', x: -8, z: -8 },
  { model: 'tree', x: 9, z: -6, rotation: 1.2 },
  { model: 'treePine', x: -10, z: 2 },
  { model: 'treePine', x: -6, z: -11, rotation: 0.6 },
  { model: 'tree', x: 7, z: 9, rotation: 2.4 },
  { model: 'treePine', x: 11, z: 3 },
  { model: 'sign', x: 2.5, z: -3, rotation: -0.3 },
  { model: 'flowers', x: -3, z: 4 },
  { model: 'flowers', x: 4, z: 5 },
  { model: 'flowersTall', x: -5, z: -3 },
  { model: 'flowersTall', x: 6, z: -2 },
  { model: 'grass', x: -2, z: -6 },
  { model: 'grass', x: 3, z: 8 },
  { model: 'grass', x: -9, z: 7 },
  { model: 'rocks', x: 8, z: -11 },
  { model: 'rocks', x: -11, z: -4 },
  { model: 'mushrooms', x: -7, z: 9 },
  { model: 'fenceStraight', x: -2, z: 11 },
  { model: 'fenceStraight', x: 0, z: 11 },
  { model: 'fenceStraight', x: 2, z: 11 },
]
