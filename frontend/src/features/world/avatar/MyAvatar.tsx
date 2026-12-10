import { useFrame } from '@react-three/fiber'
import { useDeferredValue, useMemo, useRef, type RefObject } from 'react'
import type { Group } from 'three'
import { CHARACTER_SCALE, type CharacterName } from '../assets'
import { isWindowOpen, STOPPED, takeJumpRequest, useInputStore } from '../input/inputStore'
import {
  dampAngle,
  facingAngle,
  frameDelta,
  JUMP_SECONDS,
  jumpHeight,
  stepPosition,
} from '../movement'
import type { SpawnPlan } from '../spawn'
import { reportMyPose, resendMyPose } from '../sync/reportMyPose'
import { canStandAt } from '../terrain/islandLayout'
import { headTopOf } from './headTop'
import { Nameplate } from './Nameplate'
import { useCharacter } from './useCharacter'

/** 몸을 이동 방향으로 돌리는 빠르기. 클수록 빨리 돈다. */
const TURN_SMOOTHING = 14

/** 이만큼보다 덜 움직였으면 멈춘 것으로 본다 (m). 땅 끝에 막혀 제자리걸음하지 않게 한다. */
const MOVED_EPSILON = 0.0001

/**
 * 내 아바타. 이동 입력(moveInput)을 매 프레임 읽어 움직인다.
 *
 * 창이 떠 있으면(isWindowOpen) 입력이 남아 있어도 서 있는다. 키보드·조이스틱은 키나 손가락이 움직일 때만 창을 확인하므로, 키 반복이
 * 꺼져 있거나 손가락을 멈춘 채 다른 기능의 창이 뜨면 입력이 남는다. 여기서 한 번 더 막아 그사이 걷지 않게 한다.
 *
 * 좌표는 React 상태가 아니라 three.js 객체(ref)에 바로 쓴다. 매 프레임 상태를 바꾸면 초당 60번 다시 그리게 된다 (CONVENTIONS 4장).
 * 카메라와 펫도 같은 ref로 아바타 위치를 읽는다.
 *
 * 캐릭터를 바꾸면 새 모델을 받는 동안 이전 캐릭터를 그대로 보여 준다 (useDeferredValue: 새 값으로 그리다 멈추면 이전 값을 유지).
 * Canvas 안(R3F 트리)에서 늦춰야 효과가 있다: 밖에서 늦춘 값은 Canvas가 R3F 트리로 넘길 때 다시 급한 업데이트가 된다.
 * 이 컴포넌트와 group은 그대로라 서 있던 자리도 유지된다.
 *
 * 스페이스를 누르면(takeJumpRequest) 제자리에서든 걷는 중이든 한 번 뛴다. 뛰는 동안에도 방향키로 움직일 수 있고, 땅에 닿기 전에는
 * 다시 뛰지 않는다. 높이는 jumpHeight로 계산하고 동작 JUMP만 보낸다: 다른 사람 화면도 같은 식으로 높이를 그린다 (specs/world.md "점프").
 *
 * 닉네임이 있으면 머리 위에 이름표를 띄운다. 이름표 높이는 캐릭터마다 키가 달라서 모델에서 잰다.
 *
 * 섬에 들어오면(spawn.key가 바뀌면) 그 섬에서 내 자리(spawn)로 옮긴다. 같은 섬에서는 다시 옮기지 않는다 (멤버 목록을 다시 받아도
 * 걷던 자리 그대로). 옮긴 자리는 멈춰 있어도 한 번 보내서 다른 사람 화면에도 그 자리에 보인다.
 * 자리를 정하기 전(멤버 목록이나 내 정보를 받는 중)에는 좌표를 보내지 않는다. 보내면 다른 사람 화면에서 서 있던 자리(처음엔 가운데)에 잠깐
 * 나타났다가 자리로 미끄러진다. 옮기기는 매 프레임 처리 안에서, 보내기 바로 앞에 한다 (effect에서 하면 그 사이 한 프레임이 먼저 보냄).
 */
export function MyAvatar({
  avatarRef,
  character: chosen,
  nickname,
  spawn = null,
}: {
  avatarRef: RefObject<Group | null>
  character: CharacterName
  /** 머리 위에 띄울 닉네임. null이면 이름표를 그리지 않는다 (로그인 전) */
  nickname: string | null
  /** 이 섬에서 처음 설 자리 (spawn.ts). null이면(섬 없음) 옮기지도 기다리지도 않는다 */
  spawn?: SpawnPlan | null
}) {
  const character = useDeferredValue(chosen)
  // 마지막으로 처음 자리를 정한 섬. 같은 섬이면 다시 옮기지 않는다.
  const placedKeyRef = useRef<number | null>(null)
  // 뛰어오른 뒤 지난 시간 (초). null이면 땅에 서 있다.
  const jumpElapsedRef = useRef<number | null>(null)
  const { model, play } = useCharacter(character)
  const headTop = useMemo(() => headTopOf(model, CHARACTER_SCALE), [model])

  // 우선순위 -1: 카메라(0)보다 먼저 움직여서 카메라가 이번 프레임 위치를 따라가게 한다. 같은 우선순위면 먼저 붙은 순서대로 도는데,
  // 아바타는 모델을 받은 뒤에 붙어서 카메라가 한 프레임 전 위치를 쫓게 된다. 음수는 R3F의 자동 렌더를 끄지 않는다.
  useFrame((_, rawDelta) => {
    const avatar = avatarRef.current
    if (!avatar) return
    // 새 섬이면 자리를 정할 수 있을 때 처음 자리로 옮긴다. 정하기 전에는 아래에서 보내지 않는다.
    const placing = spawn !== null && placedKeyRef.current !== spawn.key
    if (placing && spawn.ready) {
      placedKeyRef.current = spawn.key
      if (spawn.point) {
        avatar.position.x = spawn.point.x
        avatar.position.z = spawn.point.z
      }
      resendMyPose()
    }
    const delta = frameDelta(rawDelta)
    const input = isWindowOpen() ? STOPPED : useInputStore.getState().moveInput

    const from = { x: avatar.position.x, z: avatar.position.z }
    const to = stepPosition(from, input, delta, canStandAt)
    const moved = Math.hypot(to.x - from.x, to.z - from.z) > MOVED_EPSILON
    avatar.position.x = to.x
    avatar.position.z = to.z

    // 점프: 땅에 있을 때만 새로 뛴다. 창이 떠 있는 동안 눌린 것은 requestJump가 이미 버린다.
    const jumpPressed = takeJumpRequest()
    if (jumpPressed && jumpElapsedRef.current === null) jumpElapsedRef.current = 0
    if (jumpElapsedRef.current !== null) {
      jumpElapsedRef.current += delta
      if (jumpElapsedRef.current >= JUMP_SECONDS) jumpElapsedRef.current = null
    }
    const airborne = jumpElapsedRef.current !== null
    avatar.position.y = airborne ? jumpHeight(jumpElapsedRef.current ?? 0) : 0

    if (input.x !== 0 || input.y !== 0) {
      avatar.rotation.y = dampAngle(avatar.rotation.y, facingAngle(input), TURN_SMOOTHING, delta)
    }
    const animState = airborne ? 'JUMP' : moved ? 'WALK' : 'IDLE'
    // 조이스틱을 조금만 기울이면 천천히 걷는다. 걷기 애니메이션도 그만큼 느리게 틀어 발이 미끄러져 보이지 않게 한다.
    play(animState, animState === 'WALK' ? Math.hypot(input.x, input.y) : 1)
    // 다른 사람 화면에 알린다. 보내는 간격과 멈출 때 바로 보내기는 world/sync가 정한다. 처음 자리를 정하기 전이면 미룬다.
    if (placing && !spawn.ready) return
    reportMyPose({ x: to.x, z: to.z, rotY: avatar.rotation.y, animState })
  }, -1)

  return (
    <group ref={avatarRef}>
      <primitive object={model} scale={CHARACTER_SCALE} />
      {nickname && <Nameplate nickname={nickname} headTop={headTop} />}
    </group>
  )
}
