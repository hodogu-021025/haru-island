import { KEEPER_PATH } from '../terrain/islandLayout'
import { facingToward } from '../movement'

/** 섬지기가 걷는 빠르기 (m/초). 아바타보다 훨씬 느려서 따라가 말을 걸 수 있다. */
export const KEEPER_SPEED = 0.8

/** 경로의 점마다 서서 쉬는 시간 (초). */
const PAUSE_SECONDS = 2

export type KeeperPose = {
  x: number
  z: number
  /** 바라보는 y축 회전 (라디안, 정면 +z). 쉬는 동안은 다음에 걸어갈 쪽을 본다. */
  facing: number
  walking: boolean
}

/** 경로의 한 구간. 방향은 매 프레임 다시 재지 않게 미리 구해 둔다. */
type Leg = {
  from: { x: number; z: number }
  dx: number
  dz: number
  facing: number
  seconds: number
}

const legs: Leg[] = KEEPER_PATH.map((from, i) => {
  const to = KEEPER_PATH[(i + 1) % KEEPER_PATH.length] ?? from
  const dx = to.x - from.x
  const dz = to.z - from.z
  return { from, dx, dz, facing: facingToward(dx, dz), seconds: Math.hypot(dx, dz) / KEEPER_SPEED }
})

/** 경로를 한 바퀴 도는 시간 (초): 걷는 시간 + 점마다 쉬는 시간. */
const CYCLE_SECONDS = legs.reduce((sum, leg) => sum + PAUSE_SECONDS + leg.seconds, 0)

/**
 * 시각 → 섬지기의 자리 (specs/ai.md: 경로상 위치 = (서버 시각 × 속도) mod 경로 길이). 같은 시각이면 어느 브라우저에서나 같은 자리라,
 * 위치를 서버가 보내지 않아도 섬원 모두 거의 같은 곳에서 섬지기를 본다. 점마다 PAUSE_SECONDS 동안 섰다가 다음 점으로 걷는다.
 *
 * @param seconds 서버 시각 (초). 1970년부터 센 값이라 커도 나머지 계산이라 상관없다
 */
export function keeperPoseAt(seconds: number): KeeperPose {
  let t = ((seconds % CYCLE_SECONDS) + CYCLE_SECONDS) % CYCLE_SECONDS
  for (const leg of legs) {
    const { facing } = leg
    if (t < PAUSE_SECONDS) return { x: leg.from.x, z: leg.from.z, facing, walking: false }
    t -= PAUSE_SECONDS
    if (t < leg.seconds) {
      const ratio = t / leg.seconds
      return {
        x: leg.from.x + leg.dx * ratio,
        z: leg.from.z + leg.dz * ratio,
        facing,
        walking: true,
      }
    }
    t -= leg.seconds
  }
  // 소수점 오차로 한 바퀴 끝에 닿으면 첫 점에 선다.
  const first = legs[0]
  return first
    ? { x: first.from.x, z: first.from.z, facing: first.facing, walking: false }
    : { x: 0, z: 0, facing: 0, walking: false }
}
