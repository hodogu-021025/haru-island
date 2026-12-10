/**
 * 이동 계산. 화면·three.js와 떨어진 순수 함수라서 나중에 단위 테스트를 바로 붙일 수 있다.
 *
 * 카메라는 회전하지 않고 섬을 남쪽(+z)에서 내려다본다. 그래서 입력의 "화면 위쪽"은 월드의 -z, "오른쪽"은 +x다.
 */

/** 이동 입력. 키보드와 (나중의) 조이스틱이 같은 값을 쓴다. x는 오른쪽이 +, y는 화면 위쪽이 +, 길이는 0~1. */
export interface MoveInput {
  x: number
  y: number
}

export interface Position {
  x: number
  z: number
}

/** 걷는 속도 (m/s). */
export const WALK_SPEED = 4

/** 한 프레임에 계산할 최대 시간 (초). 탭을 오래 비웠다 돌아오면 첫 프레임 간격이 몇 초가 되어 순간이동하는 것을 막는다. */
export const MAX_FRAME_DELTA = 0.1

/** 길이가 1을 넘지 않게 한다. 대각선(→↑)을 누르면 √2가 되어 더 빨리 걷는 것을 막는다. */
export function clampInput(x: number, y: number): MoveInput {
  const length = Math.hypot(x, y)
  return length > 1 ? { x: x / length, y: y / length } : { x, y }
}

/** 이번 프레임에 계산할 시간 (초). 프레임마다 맨 먼저 한 번 부른다. */
export function frameDelta(rawDelta: number) {
  return Math.min(rawDelta, MAX_FRAME_DELTA)
}

/**
 * 입력만큼 한 프레임 움직인 위치. 설 수 없는 곳이면 축마다 따로 막아서, 땅 끝에 비스듬히 부딪혀도 멈추지 않고 가장자리를 따라 미끄러진다.
 * delta는 frameDelta로 자른 값이다.
 */
export function stepPosition(
  from: Position,
  input: MoveInput,
  delta: number,
  canStandAt: (x: number, z: number) => boolean,
): Position {
  return slideStep(from, input.x * WALK_SPEED * delta, -input.y * WALK_SPEED * delta, canStandAt)
}

/**
 * from에서 (dx, dz)만큼 움직인 위치. 설 수 없는 곳이면 축마다 따로 막아서 가장자리를 따라 미끄러진다. 아바타와 펫이 함께 쓴다.
 */
export function slideStep(
  from: Position,
  dx: number,
  dz: number,
  canStandAt: (x: number, z: number) => boolean,
): Position {
  const nextX = from.x + dx
  const nextZ = from.z + dz
  const x = canStandAt(nextX, from.z) ? nextX : from.x
  const z = canStandAt(x, nextZ) ? nextZ : from.z
  return { x, z }
}

/** 입력 방향을 바라보는 y축 회전 (라디안). 모델의 정면이 +z라는 기준이다. */
export function facingAngle(input: MoveInput) {
  return Math.atan2(input.x, -input.y)
}

/** 땅 위의 방향 (dx, dz)를 바라보는 y축 회전 (라디안). facingAngle과 같은 기준(정면 +z)이다. */
export function facingToward(dx: number, dz: number) {
  return Math.atan2(dx, dz)
}

/** current에서 target으로 부드럽게 다가간 값 (프레임 간격과 무관하게 같은 빠르기). */
export function damp(current: number, target: number, smoothing: number, delta: number) {
  return current + (target - current) * (1 - Math.exp(-smoothing * delta))
}

/** 각도를 -π~π로 되돌린다. */
export function wrapAngle(angle: number) {
  return Math.atan2(Math.sin(angle), Math.cos(angle))
}

/**
 * 각도용 damp. 359°에서 1°로 갈 때 한 바퀴 돌지 않고 짧은 쪽으로 돈다.
 * 결과도 -π~π로 되돌린다: 같은 방향으로 계속 돌 때 값이 한 바퀴마다 2π씩 커지면, 나중에 rotY로 보냈을 때 받는 쪽 보간이 여러 바퀴 돈다.
 */
export function dampAngle(current: number, target: number, smoothing: number, delta: number) {
  const diff = wrapAngle(target - current)
  return wrapAngle(damp(current, current + diff, smoothing, delta))
}

/** 뛰어오르는 처음 빠르기 (m/s). 중력과 함께 높이와 체공 시간을 정한다. */
export const JUMP_SPEED = 5.5

/** 점프에 쓰는 중력 (m/s²). 실제(9.8)보다 크게 해서 둥실 뜨지 않고 통통 튀는 느낌을 낸다. */
export const JUMP_GRAVITY = 18

/** 한 번 뛰어서 땅에 닿기까지 걸리는 시간 (초). 약 0.61초, 가장 높이 약 0.84m. */
export const JUMP_SECONDS = (2 * JUMP_SPEED) / JUMP_GRAVITY

/**
 * 뛰어오른 뒤 elapsed초가 지났을 때의 높이 (m). 땅에 닿은 뒤나 뛰기 전이면 0. 내 아바타와 다른 사람 아바타가 같은 식을 써서
 * 좌표를 보내지 않아도 다른 사람 화면에서 같은 높이로 뛴다 (specs/world.md "점프").
 */
export function jumpHeight(elapsed: number) {
  if (elapsed <= 0 || elapsed >= JUMP_SECONDS) return 0
  return JUMP_SPEED * elapsed - (JUMP_GRAVITY * elapsed * elapsed) / 2
}
