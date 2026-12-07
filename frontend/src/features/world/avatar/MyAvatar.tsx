import { useFrame } from '@react-three/fiber'
import type { RefObject } from 'react'
import type { Group } from 'three'
import { CHARACTER_SCALE } from '../assets'
import { useInputStore } from '../input/inputStore'
import { dampAngle, facingAngle, frameDelta, stepPosition } from '../movement'
import { canStandAt } from '../terrain/islandLayout'
import { useCharacter } from './useCharacter'

/** 몸을 이동 방향으로 돌리는 빠르기. 클수록 빨리 돈다. */
const TURN_SMOOTHING = 14

/** 이만큼보다 덜 움직였으면 멈춘 것으로 본다 (m). 땅 끝에 막혀 제자리걸음하지 않게 한다. */
const MOVED_EPSILON = 0.0001

/**
 * 내 아바타. 이동 입력(moveInput)을 매 프레임 읽어 움직인다.
 *
 * 좌표는 React 상태가 아니라 three.js 객체(ref)에 바로 쓴다. 매 프레임 상태를 바꾸면 초당 60번 다시 그리게 된다 (CONVENTIONS 4장).
 * 카메라도 같은 ref로 아바타 위치를 읽는다.
 */
export function MyAvatar({ avatarRef }: { avatarRef: RefObject<Group | null> }) {
  const { model, play } = useCharacter()

  // 우선순위 -1: 카메라(0)보다 먼저 움직여서 카메라가 이번 프레임 위치를 따라가게 한다. 같은 우선순위면 먼저 붙은 순서대로 도는데,
  // 아바타는 모델을 받은 뒤에 붙어서 카메라가 한 프레임 전 위치를 쫓게 된다. 음수는 R3F의 자동 렌더를 끄지 않는다.
  useFrame((_, rawDelta) => {
    const avatar = avatarRef.current
    if (!avatar) return
    const delta = frameDelta(rawDelta)
    const input = useInputStore.getState().moveInput

    const from = { x: avatar.position.x, z: avatar.position.z }
    const to = stepPosition(from, input, delta, canStandAt)
    const moved = Math.hypot(to.x - from.x, to.z - from.z) > MOVED_EPSILON
    avatar.position.x = to.x
    avatar.position.z = to.z

    if (input.x !== 0 || input.y !== 0) {
      avatar.rotation.y = dampAngle(avatar.rotation.y, facingAngle(input), TURN_SMOOTHING, delta)
    }
    play(moved ? 'WALK' : 'IDLE')
  }, -1)

  return (
    <group ref={avatarRef}>
      <primitive object={model} scale={CHARACTER_SCALE} />
    </group>
  )
}
