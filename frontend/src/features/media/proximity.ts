/**
 * 열린 공간의 거리 규칙 (specs/media.md "열린 공간: 거리 기반 연결"). LiveKit을 모르는 계산만 둔다.
 *
 * - 5m 안으로 들어오면 음성을 듣기 시작하고, 6m 밖으로 나가야 멈춘다. 경계에서 켜졌다 꺼졌다 하지 않게 하려는 것이다.
 * - 듣는 사람은 가까울수록 크게: 1.5m 안은 1, 6m는 0.2, 그 사이는 고르게 줄인다.
 * - 영상은 듣는 사람 중 가까운 순서로 5명까지 (섬은 최대 6명이라 나를 빼면 전원).
 */

export const HEAR_ENTER_METERS = 5
export const HEAR_LEAVE_METERS = 6
export const FULL_VOLUME_METERS = 1.5
export const MIN_VOLUME = 0.2
export const MAX_VIDEOS = 5

/** 땅 위 위치 (x·z, 미터). 높이는 보지 않는다. */
export type GroundPoint = { x: number; z: number }

export type ProximityDecision = {
  /** 소리를 듣는 사람 (userId) */
  hearing: Set<number>
  /** 듣는 사람의 볼륨 (0.2~1) */
  volumes: Map<number, number>
  /** 영상을 받는 사람. 가까운 순서 */
  videos: number[]
}

/** 거리에 따른 볼륨. 1.5m 안은 1, 6m(듣기를 멈추는 거리)에서 0.2. */
export function volumeAt(meters: number): number {
  if (meters <= FULL_VOLUME_METERS) return 1
  if (meters >= HEAR_LEAVE_METERS) return MIN_VOLUME
  const ratio = (meters - FULL_VOLUME_METERS) / (HEAR_LEAVE_METERS - FULL_VOLUME_METERS)
  return 1 - ratio * (1 - MIN_VOLUME)
}

export function groundDistance(a: GroundPoint, b: GroundPoint): number {
  return Math.hypot(a.x - b.x, a.z - b.z)
}

/**
 * 지금 거리와 직전에 듣던 사람으로 누구를 들을지 정한다.
 *
 * @param wasHearing 직전에 듣던 사람. 5m와 6m 사이에서는 직전 상태를 그대로 둔다
 * @param distances userId → 나와의 거리. 위치를 모르는 사람은 넣지 않는다 (듣지 않음)
 */
export function decideProximity(
  wasHearing: ReadonlySet<number>,
  distances: ReadonlyMap<number, number>,
): ProximityDecision {
  const hearing = new Set<number>()
  const volumes = new Map<number, number>()
  for (const [userId, meters] of distances) {
    if (!Number.isFinite(meters)) continue
    const limit = wasHearing.has(userId) ? HEAR_LEAVE_METERS : HEAR_ENTER_METERS
    // 들어올 때는 5m "안"(경계 포함), 나갈 때는 6m "밖"이어야 멈춘다.
    if (meters > limit) continue
    hearing.add(userId)
    volumes.set(userId, volumeAt(meters))
  }
  const videos = [...hearing]
    .sort((a, b) => (distances.get(a) ?? 0) - (distances.get(b) ?? 0) || a - b)
    .slice(0, MAX_VIDEOS)
  return { hearing, volumes, videos }
}
