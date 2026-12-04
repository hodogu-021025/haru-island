import { useFrame } from '@react-three/fiber'
import type { RefObject } from 'react'
import type { Group } from 'three'
import { MODEL_SCALE } from '../assets'
import { useInputStore } from '../input/inputStore'
import { dampAngle, facingAngle, MAX_FRAME_DELTA, stepPosition } from '../movement'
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

  useFrame((_, rawDelta) => {
    const avatar = avatarRef.current
    if (!avatar) return
    const delta = Math.min(rawDelta, MAX_FRAME_DELTA)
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
  })

  return (
    <group ref={avatarRef}>
      <primitive object={model} scale={MODEL_SCALE} />
    </group>
  )
}
