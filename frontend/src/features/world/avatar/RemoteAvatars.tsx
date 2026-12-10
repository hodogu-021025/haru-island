import { useFrame } from '@react-three/fiber'
import { Suspense, useDeferredValue, useMemo, useRef, useState, type RefObject } from 'react'
import type { Group } from 'three'
import { CHARACTER_SCALE, type CharacterName } from '../assets'
import { damp, dampAngle, frameDelta, JUMP_SECONDS, jumpHeight } from '../movement'
import { useRemoteStore, type RemotePose } from '../sync/remoteStore'
import { headTopOf } from './headTop'
import { Nameplate } from './Nameplate'
import { Pet } from './Pet'
import { useCharacter, type AnimState } from './useCharacter'

/**
 * 목표 좌표를 따라가는 빠르기. 이동 메시지가 100ms마다 오므로, 그 사이에 남은 거리의 약 2/3를 따라간다.
 * 더 크면 메시지마다 멈칫거리고, 더 작으면 멈춘 자리에 늦게 닿는다.
 */
const FOLLOW_SMOOTHING = 10
/** 몸을 도는 빠르기. 내 아바타(MyAvatar)와 같다. */
const TURN_SMOOTHING = 14
/** 이보다 오래 새 이동이 없다가 오면 따라가지 않고 바로 그 자리에 둔다 (ms, specs/world.md 받는 쪽). */
const SNAP_AFTER_SILENCE_MS = 1000
/** 목표와 이만큼 넘게 떨어져 있으면 따라가지 않고 바로 그 자리에 둔다 (m, specs/world.md 받는 쪽). */
const SNAP_DISTANCE = 5
/**
 * WALK인데 이보다 오래 새 이동이 없으면 서 있는 모습으로 그린다 (ms). 걷던 사람의 탭이 숨겨지면 그 탭의 프레임이 멈춰서
 * 멈출 때 보내는 IDLE이 오지 않는다. 걷는 동안에는 100ms마다 오므로 1초면 충분히 길다.
 */
const STALE_WALK_MS = 1000

/** 그리는 쪽이 매 프레임 이어 쓰는 값. three 객체의 위치와 달리 마지막으로 본 메시지를 기억한다. */
type Follow = { receivedAt: number }

/**
 * 다른 사람의 점프. 높이는 보내지 않으므로, JUMP를 처음 받은 때부터 내 아바타와 같은 식(jumpHeight)으로 그린다.
 *
 * @param startedAt JUMP를 처음 받은 때 (performance.now 기준 ms). null이면 땅에 서 있다
 * @param lastState 마지막으로 본 동작. JUMP가 아니었다가 JUMP가 되면 새로 뛴 것이다
 */
type Jump = { startedAt: number | null; lastState: AnimState }

/**
 * 같은 섬에 있는 다른 사람들의 아바타 (specs/world.md 받는 쪽). 누가 있는지(userIds)만 구독해서, 사람이 들어오고 나갈 때만
 * 다시 그린다. 좌표는 아바타마다 useFrame에서 getState()로 읽는다 (CONVENTIONS 4장).
 *
 * @param nicknames userId → 닉네임. 없는 사람은 이름표 없이 그린다 (방금 섬에 들어와 섬 정보를 다시 받는 중)
 */
export function RemoteAvatars({ nicknames }: { nicknames: Record<number, string> }) {
  const userIds = useRemoteStore((state) => state.userIds)
  return (
    <>
      {userIds.map((userId) => (
        <RemoteAvatar key={userId} userId={userId} nickname={nicknames[userId] ?? null} />
      ))}
    </>
  )
}

/**
 * 다른 사람 한 명. 위치를 맡는 group은 기다리지 않고(Suspense 밖) 바로 붙여서, 모델을 받는 동안에도 좌표를 따라간다.
 * 캐릭터와 펫은 따로 기다린다: 한 사람의 모델을 받는 동안 다른 사람과 섬이 사라지지 않게 한다.
 */
function RemoteAvatar({ userId, nickname }: { userId: number; nickname: string | null }) {
  // 생김새는 이 사람 것만 구독한다. 문자열이라 다른 사람이 바뀌어도 다시 그리지 않는다.
  const character = useRemoteStore((state) => state.looks[userId]?.character)
  const pet = useRemoteStore((state) => state.looks[userId]?.pet ?? null)
  const groupRef = useRef<Group>(null)
  const animRef = useRef<AnimState>('IDLE')
  const followRef = useRef<Follow | null>(null)
  const jumpRef = useRef<Jump>({ startedAt: null, lastState: 'IDLE' })
  // 처음 붙을 때 받은 자리에 둔다. 펫이 처음 자리를 주인 위치로 잡으므로(Pet의 layout effect) 그 전에 정해져 있어야 한다.
  const [initial] = useState(() => {
    const pose = useRemoteStore.getState().poses[userId]
    return { position: [pose?.x ?? 0, 0, pose?.z ?? 0] as const, rotY: pose?.rotY ?? 0 }
  })

  // 우선순위 -1: 내 아바타와 같이 펫(-0.5)과 애니메이션(0)보다 먼저 움직인다.
  useFrame((_, rawDelta) => {
    const group = groupRef.current
    const pose = useRemoteStore.getState().poses[userId]
    if (!group || !pose) return
    const now = performance.now()
    followRef.current = followPose(group, pose, followRef.current, frameDelta(rawDelta))
    const jumping = followJump(group, pose, jumpRef.current, now)
    animRef.current = jumping
      ? 'JUMP'
      : pose.animState === 'JUMP' ||
          (pose.animState === 'WALK' && now - pose.receivedAt > STALE_WALK_MS)
        ? 'IDLE'
        : pose.animState
  }, -1)

  return (
    <>
      <group ref={groupRef} position={initial.position} rotation-y={initial.rotY}>
        <Suspense fallback={null}>
          {character && <RemoteBody character={character} nickname={nickname} animRef={animRef} />}
        </Suspense>
      </group>
      <Suspense fallback={null}>{pet && <Pet name={pet} ownerRef={groupRef} />}</Suspense>
    </>
  )
}

/**
 * 목표 좌표 쪽으로 group을 옮긴다. 새 이동이 1초 넘게 끊겼다가 왔거나 5m 넘게 떨어져 있으면 바로 맞춘다: 탭을 숨겼다 돌아왔을 때나
 * 오래 멈춰 있던 사람이 움직일 때 섬을 가로질러 미끄러지지 않게 한다.
 */
function followPose(
  group: Group,
  pose: RemotePose,
  previous: Follow | null,
  delta: number,
): Follow {
  const fresh = previous === null || pose.receivedAt !== previous.receivedAt
  const silentTooLong =
    previous !== null && pose.receivedAt - previous.receivedAt > SNAP_AFTER_SILENCE_MS
  const far = Math.hypot(pose.x - group.position.x, pose.z - group.position.z) > SNAP_DISTANCE
  if ((fresh && silentTooLong) || far) {
    group.position.x = pose.x
    group.position.z = pose.z
    group.rotation.y = pose.rotY
  } else {
    group.position.x = damp(group.position.x, pose.x, FOLLOW_SMOOTHING, delta)
    group.position.z = damp(group.position.z, pose.z, FOLLOW_SMOOTHING, delta)
    group.rotation.y = dampAngle(group.rotation.y, pose.rotY, TURN_SMOOTHING, delta)
  }
  return { receivedAt: pose.receivedAt }
}

/**
 * 받은 동작이 JUMP로 바뀌면 그때부터 높이를 그린다. 땅에 닿는 시간(JUMP_SECONDS)이 지나면 내려놓는다. 땅에 닿기 전에 다음 동작이
 * 먼저 와도(메시지 간격이 들쑥날쑥) 하늘에서 뚝 떨어지지 않게 끝까지 그린다. 뛰는 중이면 true.
 */
function followJump(group: Group, pose: RemotePose, jump: Jump, now: number): boolean {
  if (pose.animState === 'JUMP' && jump.lastState !== 'JUMP') jump.startedAt = pose.receivedAt
  jump.lastState = pose.animState
  if (jump.startedAt !== null && (now - jump.startedAt) / 1000 >= JUMP_SECONDS)
    jump.startedAt = null
  group.position.y = jump.startedAt === null ? 0 : jumpHeight((now - jump.startedAt) / 1000)
  return jump.startedAt !== null
}

/**
 * 캐릭터 모델과 이름표. 캐릭터가 바뀌면(LOOK) 새 모델을 받는 동안 이전 캐릭터를 보여 준다 (MyAvatar와 같은 useDeferredValue).
 * 동작은 부모가 정한 animRef를 매 프레임 읽어 튼다.
 */
function RemoteBody({
  character: chosen,
  nickname,
  animRef,
}: {
  character: CharacterName
  nickname: string | null
  animRef: RefObject<AnimState>
}) {
  const character = useDeferredValue(chosen)
  const { model, play } = useCharacter(character)
  const headTop = useMemo(() => headTopOf(model, CHARACTER_SCALE), [model])

  // 우선순위 -0.9: 부모(-1)가 이번 프레임의 동작을 고른 뒤, 애니메이션(0)을 진행하기 전에 바꾼다.
  useFrame(() => play(animRef.current), -0.9)

  return (
    <>
      <primitive object={model} scale={CHARACTER_SCALE} />
      {nickname && <Nameplate nickname={nickname} headTop={headTop} />}
    </>
  )
}
