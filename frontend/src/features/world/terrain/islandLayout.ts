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

/** (x, z)가 땅 위인지. 아바타 둘레(EDGE_MARGIN)가 모두 땅 위여야 한다. 소품은 보지 않는다 (canStandAt). */
export function isOnGround(x: number, z: number) {
  return (
    isTileAt(x - EDGE_MARGIN, z - EDGE_MARGIN) &&
    isTileAt(x + EDGE_MARGIN, z - EDGE_MARGIN) &&
    isTileAt(x - EDGE_MARGIN, z + EDGE_MARGIN) &&
    isTileAt(x + EDGE_MARGIN, z + EDGE_MARGIN)
  )
}

/** (x, z)에 아바타가 설 수 있는지. 땅 위이고, 나무·바위·울타리·게시판 같은 막힌 자리(BLOCKERS)에 몸이 닿지 않아야 한다. */
export function canStandAt(x: number, z: number) {
  return isOnGround(x, z) && !BLOCKERS.some((blocker) => touches(blocker, x, z))
}

interface PropPlacement {
  model: ModelName
  /** 땅 위의 위치 (m). */
  x: number
  z: number
  /** y축 회전 (라디안). */
  rotation?: number
}

/**
 * 캘린더 게시판 (specs/calendar.md: 섬 중앙의 게시판). 섬 가운데(0, 0)에서 화면 위쪽(-z)으로 조금 떨어진 곳에
 * 카메라 쪽(+z)을 보고 선다. 아바타는 게시판을 지나가지 못한다 (BLOCKERS).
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
 * 나무·꽃·풀과 처음 서는 자리(SPAWN_POINTS)에서 1m 넘게 떨어지게 찍었다. 섬지기는 아무것에도 막히지 않고, 아바타가 섬지기에게 막히거나
 * 비켜선다 (avatar/bodies.ts).
 */
export const KEEPER_PATH: readonly { x: number; z: number }[] = [
  { x: -3, z: -5 },
  { x: -7, z: -5 },
  { x: -7, z: -1 },
  { x: -4.5, z: -0.5 },
]

/** 섬지기 센서: 섬지기를 따라다니며, 이 반지름 안에 들어오면 `[F] 섬지기와 대화`를 띄운다 (나가는 기준은 NOTICE_BOARD_SENSOR와 같은 방식). */
export const KEEPER_SENSOR = { enterRadius: 1.8, leaveRadius: 2.2 } as const

/**
 * 섬지기 몸통의 반지름 (m). 모델 몸통이 가로세로 약 0.76m(1.26m × KEEPER_SCALE 0.6)라 그만큼 둔다. 아바타는 섬지기 중심에서 이것과 AVATAR_RADIUS를 더한 만큼 떨어져 선다 (avatar/bodies.ts).
 * 대화 센서(KEEPER_SENSOR.enterRadius)보다 훨씬 안쪽이라 다가가 말을 걸 수 있다.
 */
export const KEEPER_RADIUS = 0.4

/**
 * (centerX, centerZ)를 둘러싼 원 위의 점들. 각도는 +x에서 +z 쪽으로 잰다 (도).
 * 카메라가 +z 쪽에서 보므로 90°가 화면 앞쪽(카메라 쪽), 270°가 뒤쪽(게시판 쪽)이다.
 */
function pointAround(centerX: number, centerZ: number, radius: number, degree: number) {
  const radians = (degree * Math.PI) / 180
  return { x: centerX + radius * Math.cos(radians), z: centerZ + radius * Math.sin(radians) }
}

function pointsAround(
  centerX: number,
  centerZ: number,
  radius: number,
  degrees: readonly number[],
): { x: number; z: number }[] {
  return degrees.map((degree) => pointAround(centerX, centerZ, radius, degree))
}

/**
 * 회의 탁자 (specs/world.md "회의 탁자"). 섬 가운데에서 남쪽(카메라 쪽, +z)으로 2m 내려온 둥근 탁자이고, 아바타는 지나가지 못한다 (BLOCKERS).
 * radius는 상판의 반지름이자 막는 반지름이다.
 *
 * 가운데(0, 0)에 두면 회의 구역(MEETING_ZONE)의 북쪽 절반이 게시판 센서(NOTICE_BOARD_SENSOR, z −0.6까지)와 겹쳐서, 발표자 방석에
 * 서기만 해도 `[F] 캘린더 열기`가 떴다. z가 1.85 이상이면 두 구역이 닿지 않는다 (회의 구역의 북쪽 끝 z − 2.45 > −0.6).
 */
export const MEETING_TABLE = { x: 0, z: 2, radius: 0.9 } as const

/** 처음 서는 자리가 회의 탁자 가운데에서 떨어진 거리 (m). */
const SPAWN_RADIUS = 3

/**
 * 섬에 들어올 때 서는 자리. 섬 인원 상한(6명)만큼 있고, 회의 탁자에서 SPAWN_RADIUS만큼 떨어져 게시판 반대쪽(+z)과 양옆에 둘러선다.
 * 탁자 자리에는 설 수 없고, 모두 한 자리에 서면 아바타가 겹쳐서 한 명처럼 보인다. 게시판 센서와 회의 구역 밖이라 들어오자마자 `[F] 캘린더 열기`가 뜨지 않는다.
 * 앞 순서(섬장, 첫 섬원)부터 카메라 앞에서 좌우로 나란히 서게 60°·120°를 먼저 두고 바깥쪽(20°·160°, -20°·200°)으로 넓혀 간다.
 */
export const SPAWN_POINTS: readonly { x: number; z: number }[] = pointsAround(
  MEETING_TABLE.x,
  MEETING_TABLE.z,
  SPAWN_RADIUS,
  [60, 120, 20, 160, -20, 200],
)

/**
 * 아바타가 처음 그려질 때 서는 자리. 처음 자리(SPAWN_POINTS)를 정하면 그리로 옮기고, 정하지 못하면(멤버 목록을 받지 못함,
 * 내가 목록에 없음, 섬이 없는 개발 화면) 여기에 그대로 선다. 섬 가운데(0, 0)는 회의 구역 안이라 쓰지 않는다.
 * 처음 자리들보다 1m 더 카메라 쪽이라 누구의 자리와도 겹치지 않고(가장 가까운 자리와 2m), 회의 구역 밖이다.
 */
export const DEFAULT_START = {
  x: MEETING_TABLE.x,
  z: MEETING_TABLE.z + SPAWN_RADIUS + 1,
} as const

/** 방석이 탁자 가운데에서 떨어진 거리 (m). 탁자에 몸이 닿는 거리(radius + AVATAR_RADIUS = 1.25m)보다 바깥이라 방석 위에 설 수 있다. */
const MEETING_SEAT_RADIUS = 1.7

/**
 * 발표자 방석: 탁자 북쪽(게시판 쪽, 270°). 회의 구도에서 발표자가 여기 서서 카메라 쪽을 본다 (specs/world.md "회의 구도").
 */
export const MEETING_PRESENTER_SEAT = pointAround(
  MEETING_TABLE.x,
  MEETING_TABLE.z,
  MEETING_SEAT_RADIUS,
  270,
)

/**
 * 참여자 방석 5개. 섬 멤버 순서로 고정해 쓴다: 섬장 다음 사람이 첫 자리. 카메라 쪽 가운데(90°)부터 양옆(150°·30°), 그다음 발표자
 * 양옆(210°·330°) 순서라, 사람이 적을 때는 모두 화면 아래쪽(탁자 앞)에 선다.
 */
export const MEETING_AUDIENCE_SEATS: readonly { x: number; z: number }[] = pointsAround(
  MEETING_TABLE.x,
  MEETING_TABLE.z,
  MEETING_SEAT_RADIUS,
  [90, 150, 30, 210, 330],
)

/** 탁자 둘레의 방석 6개 (섬 인원 상한): 발표자 방석이 맨 앞, 그다음 참여자 방석. 낮아서 밟고 서며 막지 않는다. */
export const MEETING_SEATS: readonly { x: number; z: number }[] = [
  MEETING_PRESENTER_SEAT,
  ...MEETING_AUDIENCE_SEATS,
]

/**
 * 회의 구역: 탁자 가운데에서 enterRadius 안에 서면 회의에 들어간 것으로, leaveRadius 밖으로 나가면 나온 것으로 본다
 * (경계에서 깜빡이지 않게 다르게 둔다). 방석(1.7m)은 안쪽이고, 처음 서는 자리(SPAWN_RADIUS 3m)는 바깥이라 섬에 들어오자마자
 * 회의에 끼지 않는다.
 *
 * leaveRadius의 두 배(4.9m)가 근접 음성·화상이 듣기 시작하는 거리(5m, specs/media.md)보다 작아야 한다. 그래야 구역 안의 두 사람이
 * 어디에 서 있든 서로의 소리와 카메라를 받는다 (회의 구도에서 카메라를 켠 사람의 영상이 빠지지 않는다).
 */
export const MEETING_ZONE = { enterRadius: 2.2, leaveRadius: 2.45 } as const

/**
 * (x, z)에 선 사람이 회의 탁자 곁에 있는지.
 *
 * @param wasAt 직전에 곁에 있었는지. 있었으면 leaveRadius, 아니면 enterRadius로 잰다
 */
export function isAtMeetingTable(wasAt: boolean, x: number, z: number): boolean {
  const distance = Math.hypot(x - MEETING_TABLE.x, z - MEETING_TABLE.z)
  return distance <= (wasAt ? MEETING_ZONE.leaveRadius : MEETING_ZONE.enterRadius)
}

/**
 * 발표 무대의 스크린 (specs/world.md "발표 무대"). 섬 동쪽, 소나무(11, 3)의 서쪽에 남북으로 길게 서서 섬 가운데 쪽(서쪽)을 본다.
 * (x, z)는 스크린 가운데의 땅 위 자리, width·height는 스크린 판의 크기(m), rotation은 정면(+z)이 서쪽(−x)을 보게 하는 y축 회전이다.
 */
export const STAGE_SCREEN = {
  x: 8.8,
  z: 2.4,
  width: 6,
  height: 3,
  rotation: -Math.PI / 2,
} as const

/**
 * 발표 무대의 마이크. 스크린 북쪽 끝에서 서북쪽으로 조금 떨어져 선다 (전에 키 큰 꽃이 있던 자리 근처). 마이크 동쪽에 선 사람이 쓰도록
 * 정면(+z)이 스크린 쪽(동쪽, +x)을 본다.
 */
export const STAGE_MIC = { x: 6, z: -2.2, rotation: Math.PI / 2 } as const

/** 마이크가 막는 원: 기둥에서 정면(마이크 머리가 나온 쪽)으로 forward만큼 옮긴 자리에 반지름 radius (m). */
const STAGE_MIC_BLOCK = { forward: 0.18, radius: 0.32 } as const

/**
 * 소품 배치. 나무·바위·표지판·울타리는 아바타가 지나가지 못한다 (PROP_FOOTPRINTS).
 * 가운데 조금 남쪽에는 회의 탁자(MEETING_TABLE)가, 그 둘레에는 아바타가 처음 서는 자리(SPAWN_POINTS)가 있어 그 근처는 비워 둔다.
 */
export const PROPS: readonly PropPlacement[] = [
  { model: 'tree', x: -8, z: -8 },
  { model: 'tree', x: 9, z: -6, rotation: 1.2 },
  { model: 'treePine', x: -10, z: 2 },
  { model: 'treePine', x: -6, z: -11, rotation: 0.6 },
  { model: 'tree', x: 7, z: 9, rotation: 2.4 },
  { model: 'treePine', x: 11, z: 3 },
  // 게시판 오른쪽 끝과 사이에 아바타가 곧장 지나갈 틈을 둔다. 더 붙이면 곧장은 막히고 비스듬히만 몸이 겹치며 빠져나간다.
  { model: 'sign', x: 3, z: -3, rotation: -0.3 },
  { model: 'flowers', x: -3, z: 4 },
  { model: 'flowers', x: 4, z: 5 },
  { model: 'flowersTall', x: -5, z: -3 },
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

/** 아바타 몸통의 반지름 (m). 막힌 자리에서 이만큼 떨어져 선다. 땅 끝의 EDGE_MARGIN과 비슷하게 둔다. */
export const AVATAR_RADIUS = 0.35

/**
 * 땅 위에서 본 막힌 모양 (m, 소품의 위치·회전 기준). 둥근 것은 원, 길쭉한 것은 상자다.
 * offsetZ는 모양의 가운데가 소품의 기준점에서 앞(+z)으로 떨어진 거리다 (울타리 모델은 기준점보다 앞에 서 있다).
 */
type Footprint =
  | { shape: 'circle'; radius: number }
  | { shape: 'box'; halfX: number; halfZ: number; offsetZ?: number }

/**
 * 소품마다 막는 모양. 모델 크기(MODEL_SCALE을 곱한 값)에서 잡았다.
 * - 나무는 잎 전체(반지름 약 1.1m, 소나무 0.94m)가 아니라 그보다 조금 안쪽까지만 막아서, 위에서 보면 잎 가장자리 아래까지 다가간다.
 * - 꽃·풀·버섯은 낮아서 밟고 지나가도 어색하지 않아 막지 않는다.
 */
const PROP_FOOTPRINTS: Partial<Record<ModelName, Footprint>> = {
  tree: { shape: 'circle', radius: 0.6 },
  treePine: { shape: 'circle', radius: 0.5 },
  rocks: { shape: 'circle', radius: 0.55 },
  sign: { shape: 'box', halfX: 0.48, halfZ: 0.14 },
  fenceStraight: { shape: 'box', halfX: 1, halfZ: 0.14, offsetZ: 0.84 },
}

/** 캘린더 게시판이 막는 모양 (NoticeBoard.tsx의 두 기둥과 판, BOARD_SCALE을 곱한 크기). */
const NOTICE_BOARD_FOOTPRINT: Footprint = { shape: 'box', halfX: 1.35, halfZ: 0.18, offsetZ: -0.05 }

interface Blocker {
  x: number
  z: number
  rotation: number
  footprint: Footprint
}

/**
 * 아바타가 지나가지 못하는 자리. 물리 엔진 없이 원·상자 판정만 한다: 섬이 작고 소품이 스무 개 남짓이라 이것으로 충분하다.
 * 막히면 slideStep이 축마다 따로 막아서, 비스듬히 부딪히면 멈추지 않고 옆으로 비껴 걷는다. 펫도 같은 판정(canStandAt)으로 피한다.
 * 처음 서는 자리(SPAWN_POINTS)와 게시판·섬지기 센서, 섬지기 산책길(KEEPER_PATH), 회의 탁자의 방석(MEETING_SEATS)은 이 자리 밖이다.
 * 발표 무대(스크린, 마이크)는 섬 동쪽에 있어 이들과 멀다.
 */
const BLOCKERS: readonly Blocker[] = [
  ...PROPS.flatMap(({ model, x, z, rotation = 0 }) => {
    const footprint = PROP_FOOTPRINTS[model]
    return footprint ? [{ x, z, rotation, footprint }] : []
  }),
  { x: NOTICE_BOARD.x, z: NOTICE_BOARD.z, rotation: 0, footprint: NOTICE_BOARD_FOOTPRINT },
  {
    x: MEETING_TABLE.x,
    z: MEETING_TABLE.z,
    rotation: 0,
    footprint: { shape: 'circle', radius: MEETING_TABLE.radius },
  },
  // 스크린: 판과 양쪽 기둥까지 (기둥 0.18m씩). 두께는 발(앞뒤 1.1m)이 아니라 판 기준이라, 앞뒤로는 판 가까이 다가선다.
  {
    x: STAGE_SCREEN.x,
    z: STAGE_SCREEN.z,
    rotation: STAGE_SCREEN.rotation,
    footprint: { shape: 'box', halfX: STAGE_SCREEN.width / 2 + 0.18, halfZ: 0.12 },
  },
  // 마이크: 머리가 정면으로 0.3m쯤 나와 있어서, 막는 원을 기둥이 아니라 머리 쪽으로 옮겨 둔다. 그래야 앞에 선 캐릭터의 몸에
  // 마이크 머리가 파묻히지 않는다 (정면으로는 기둥에서 0.85m, 뒤로는 0.49m까지 다가선다).
  {
    x: STAGE_MIC.x + Math.sin(STAGE_MIC.rotation) * STAGE_MIC_BLOCK.forward,
    z: STAGE_MIC.z + Math.cos(STAGE_MIC.rotation) * STAGE_MIC_BLOCK.forward,
    rotation: 0,
    footprint: { shape: 'circle', radius: STAGE_MIC_BLOCK.radius },
  },
]

/** (x, z)에 선 아바타의 몸(반지름 AVATAR_RADIUS)이 이 막힌 자리에 닿는지. */
function touches({ x: bx, z: bz, rotation, footprint }: Blocker, x: number, z: number) {
  const dx = x - bx
  const dz = z - bz
  if (footprint.shape === 'circle') {
    return Math.hypot(dx, dz) < footprint.radius + AVATAR_RADIUS
  }
  // 소품의 회전(three.js의 y축 회전)을 되돌려 상자 기준 좌표로 바꾼 뒤, 상자에서 가장 가까운 점까지의 거리를 잰다.
  const cos = Math.cos(rotation)
  const sin = Math.sin(rotation)
  const localX = cos * dx - sin * dz
  const localZ = sin * dx + cos * dz - (footprint.offsetZ ?? 0)
  const outX = Math.max(Math.abs(localX) - footprint.halfX, 0)
  const outZ = Math.max(Math.abs(localZ) - footprint.halfZ, 0)
  return Math.hypot(outX, outZ) < AVATAR_RADIUS
}
