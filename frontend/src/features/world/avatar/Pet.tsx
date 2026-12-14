import { useFrame } from '@react-three/fiber'
import { useDeferredValue, useLayoutEffect, useRef, type RefObject } from 'react'
import type { Group, Object3D } from 'three'
import { PET_SCALE, type PetName } from '../assets'
import { dampAngle, frameDelta } from '../movement'
import { canStandAt } from '../terrain/islandLayout'
import { initialPetState, stepPet, type PetState } from './petFollow'
import { usePet } from './usePet'

/** 몸을 도는 빠르기. 아바타(14)보다 조금 느려서 귀엽게 따라 돈다. */
const TURN_SMOOTHING = 10

/**
 * 주인 아바타를 따라다니는 펫. 주인은 ownerRef가 가리키는 객체(아바타의 group)이고, 위치와 바라보는 방향만 읽는다.
 *
 * 내 아바타와 다른 섬원의 아바타에 똑같이 붙인다. 펫 위치는 서버에 보내지 않고 화면마다 따로 계산한다 (specs/world.md "펫").
 * 좌표는 React 상태가 아니라 ref에 둔다 (매 프레임 다시 그리지 않게, CONVENTIONS 4장).
 *
 * 펫을 바꾸면 새 모델을 받는 동안 이전 펫을 그대로 보여 준다 (MyAvatar의 캐릭터와 같은 useDeferredValue, Canvas 안에서 늦춤).
 */
export function Pet({
  name: chosen,
  ownerRef,
}: {
  name: PetName
  ownerRef: RefObject<Object3D | null>
}) {
  const name = useDeferredValue(chosen)
  const { model, play } = usePet(name)
  const groupRef = useRef<Group>(null)
  const stateRef = useRef<PetState | null>(null)

  // 처음 나타날 때 주인 옆에 둔다. 펫을 바꿔도 이 컴포넌트는 그대로라 자리가 유지된다.
  useLayoutEffect(() => {
    const owner = ownerRef.current
    const group = groupRef.current
    if (!owner || !group || stateRef.current) return
    const state = initialPetState(
      { x: owner.position.x, z: owner.position.z },
      owner.rotation.y,
      canStandAt,
    )
    stateRef.current = state
    group.position.set(state.position.x, 0, state.position.z)
    group.rotation.y = state.facing
  }, [ownerRef])

  // 우선순위 -0.5: 주인 아바타(-1)가 이번 프레임에 움직인 뒤에 따라간다. 음수라서 R3F의 자동 렌더를 끄지 않는다.
  useFrame((_, rawDelta) => {
    const owner = ownerRef.current
    const group = groupRef.current
    if (!owner || !group) return
    const delta = frameDelta(rawDelta)
    const ownerPosition = { x: owner.position.x, z: owner.position.z }
    const previous =
      stateRef.current ?? initialPetState(ownerPosition, owner.rotation.y, canStandAt)
    const next = stepPet(previous, ownerPosition, owner.rotation.y, delta, canStandAt)
    stateRef.current = next

    group.position.x = next.position.x
    group.position.z = next.position.z
    group.rotation.y = dampAngle(group.rotation.y, next.facing, TURN_SMOOTHING, delta)
    play(next.anim)
  }, -0.5)

  return (
    <group ref={groupRef}>
      <primitive object={model} scale={PET_SCALE} />
    </group>
  )
}
