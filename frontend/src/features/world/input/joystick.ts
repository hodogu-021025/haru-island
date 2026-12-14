import type { MoveInput } from '../movement'
import { STOPPED } from './inputStore'

/**
 * 터치 조이스틱 계산. 화면과 떨어진 순수 함수라서 나중에 단위 테스트를 바로 붙일 수 있다.
 */

/** 손잡이를 이만큼(px) 끌면 최대 속도다. 손잡이 그림도 이 반지름 밖으로 나가지 않는다. */
export const JOYSTICK_RADIUS = 50

/** 반지름의 이 비율보다 덜 끌면 걷지 않는다. 손가락을 얹기만 해도 떨려서 아바타가 꿈틀대는 것을 막는다. */
const DEAD_ZONE = 0.15

/**
 * 걷기 시작하면 이 속도(최대의 비율)부터 걷는다. 더 느리면 걷기 애니메이션을 느리게 틀어도 다리가 굼떠 보인다.
 * 걷기 애니메이션은 이동 속도에 맞춰 재생 속도를 바꾼다 (MyAvatar).
 */
const MIN_SPEED = 0.5

/**
 * 누른 곳에서 손가락까지 끈 거리(px, 화면 좌표: 오른쪽 +x, 아래 +y)를 이동 입력으로 바꾼다.
 * 방향은 끈 방향 그대로이고, 세기는 데드존을 넘으면 MIN_SPEED에서 1까지 거리에 비례한다.
 */
export function joystickInput(dx: number, dy: number): MoveInput {
  const distance = Math.hypot(dx, dy)
  const reach = distance / JOYSTICK_RADIUS
  if (reach < DEAD_ZONE) return STOPPED
  const strength = Math.min((reach - DEAD_ZONE) / (1 - DEAD_ZONE), 1)
  const speed = MIN_SPEED + (1 - MIN_SPEED) * strength
  // 이동 입력의 y는 화면 위쪽이 +라서 화면 좌표의 y를 뒤집는다.
  return { x: (dx / distance) * speed, y: (-dy / distance) * speed }
}

/** 손잡이 그림을 놓을 자리. 반지름 밖으로 끌어도 테두리에 붙는다. */
export function knobOffset(dx: number, dy: number): { x: number; y: number } {
  const distance = Math.hypot(dx, dy)
  if (distance <= JOYSTICK_RADIUS) return { x: dx, y: dy }
  return { x: (dx / distance) * JOYSTICK_RADIUS, y: (dy / distance) * JOYSTICK_RADIUS }
}
