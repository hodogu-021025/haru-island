import { useFrame } from '@react-three/fiber'
import { useEffect, useMemo, useRef, useState, type RefObject } from 'react'
import type { Group } from 'three'
import { PET_SCALE, type PetName } from '../assets'
import { headTopOf } from '../avatar/headTop'
import { Nameplate } from '../avatar/Nameplate'
import { SpeechBubble } from '../avatar/SpeechBubble'
import { usePet } from '../avatar/usePet'
import { ProximitySensor } from '../interaction/ProximitySensor'
import { dampAngle, facingToward, frameDelta } from '../movement'
import { serverNow } from '../sync/serverClock'
import { KEEPER_SENSOR } from '../terrain/islandLayout'
import { KEEPER_SPEED, keeperPoseAt } from './keeperPath'
import { isTalkingToKeeper } from './keeperTalk'

/** 섬지기 모델. 펫과 같은 Kenney Cube Pets의 토끼다 (specs/ai.md). */
const KEEPER_MODEL: PetName = 'animal-bunny'

/** 펫 토끼보다 1.5배 크게 그려, 펫으로 토끼를 데리고 다니는 사람과 헷갈리지 않게 한다. 이름표도 단다. */
const KEEPER_SCALE = PET_SCALE * 1.5

/** 계산된 자리에서 벌어졌을 때 따라잡는 빠르기 (m/초). 경로를 걷는 것보다 빨라야 따라잡아서 뛰는 동작을 튼다. */
const CATCH_UP_SPEED = KEEPER_SPEED * 2.5

/**
 * 대화 말고 다른 까닭으로 벌어졌을 때 뛰어가 따라잡는 최대 거리 (m). 처음 서버 시각을 받아 내 시계와의 차이만큼 자리가 바뀐 것
 * (보통 몇 초 = 몇 m 안)은 뛰어가고, 더 먼 것(탭을 오래 숨겼다 돌아옴)은 섬을 가로질러 헤매지 않게 바로 옮긴다.
 */
const CATCH_UP_MAX_DISTANCE = 2

/** 계산된 자리에서 이만큼 안이면 경로 위에 있는 것으로 본다 (m). 한 프레임에 걷는 거리(약 0.013m)보다 넉넉하다. */
const ON_PATH_DISTANCE = 0.05

/** 몸을 도는 빠르기. */
const TURN_SMOOTHING = 8

/** 인사 말풍선을 띄워 두는 시간 (ms). 아바타 근접 말풍선(chat의 bubbleStore)과 같은 4초다. */
const GREETING_MS = 4000

/**
 * 인사한 뒤 이 시간 안에 다시 다가오면 인사하지 않는다 (ms). 센서 언저리를 오가거나 잠깐 물러섰다 오면서 같은 인사를 거듭 띄우지 않게 한다.
 * 다가와 있는 동안 섬지기는 멈춰 나를 보고 있으므로 인사를 다시 하지 않아도 어색하지 않다.
 */
const GREET_AGAIN_AFTER_MS = 20_000

/** 섬지기가 건네는 인사. 닉네임이 없으면(로그인 전 개발 화면) 이름 없이 인사한다. */
function greetingFor(nickname: string | null): string {
  return nickname ? `${nickname}님 안녕하세요!` : '안녕하세요!'
}

/** 내 아바타가 이만큼보다 더 가까워졌으면 섬지기 쪽으로 걸어온 것으로 본다 (m, 한 프레임). 서 있을 때의 계산 오차는 넘지 않는다. */
const APPROACH_EPSILON = 0.0001

/**
 * 내 아바타가 섬지기 곁에 있는지. 대화 센서(ProximitySensor)와 같은 거리로, 들어갈 때는 enterRadius 안, 나올 때는 leaveRadius 밖에서
 * 바꾼다 (경계에서 깜빡이지 않게). 센서는 [F] 안내를 위해 가장 나중에 들어간 센서 하나만 알려 주므로(게시판과 겹치면 게시판일 수 있음)
 * 섬지기는 자기 거리를 따로 잰다.
 */
function isNear(wasNear: boolean, distance: number): boolean {
  return distance <= (wasNear ? KEEPER_SENSOR.leaveRadius : KEEPER_SENSOR.enterRadius)
}

/**
 * AI 섬지기 NPC (specs/ai.md "섬지기 NPC"). 산책 경로(KEEPER_PATH)를 따라 늘 돌아다니고, 위치는 서버 시각으로 계산한다
 * (keeperPath.ts). 서버가 위치를 보내지 않아 섬원 모두 거의 같은 자리에서 본다.
 *
 * 둘레에 센서가 따라다녀서, 내 아바타가 다가가면 interactionStore의 nearby가 'keeper'가 된다 (안내와 AI 창 열기는 부르는 화면이 함).
 * 내가 섬지기 쪽으로 걸어 곁(센서 거리)에 오면 "(닉네임)님 안녕하세요!" 말풍선을 4초 띄우고(GREET_AGAIN_AFTER_MS 안에 다시 오면 띄우지
 * 않음), 곁에 있는 동안 내 화면에서만 멈춰 나를 바라본다. 말을 걸어 AI 창을 연 동안(keeperTalk.ts)도 같다. 멀어지면 계산된 자리로
 * 뛰어 돌아간다. 가만히 서 있는 내 곁을 섬지기가 지나가는 것은 다가간 것으로 치지 않는다: 산책길 가까이 서 있기만 해도(처음 서는 자리
 * 하나가 산책길에서 1.4m) 섬지기가 옆에 멈춰 서 버리지 않게 한다.
 * 다른 사람 화면에서는 계속 걷고 인사도 보이지 않는다 (서버로 보내지 않음).
 * 섬지기는 막히지 않고, 내 아바타가 섬지기에게 막히거나 걸어오는 섬지기에 밀려 비켜선다 (keeperRef를 MyAvatar가 읽음).
 *
 * 좌표는 ref에 두고 매 프레임 직접 바꾼다 (CONVENTIONS: 매 프레임 바뀌는 값은 React 상태로 다루지 않음).
 */
export function IslandKeeper({
  avatarRef,
  keeperRef: groupRef,
  nickname = null,
}: {
  avatarRef: RefObject<Group | null>
  /** 섬지기의 group. 내 아바타가 이 자리로 섬지기에게 막히고 밀린다 */
  keeperRef: RefObject<Group | null>
  /** 내 닉네임. 인사에 넣는다. null이면(로그인 전) 이름 없이 인사한다 */
  nickname?: string | null
}) {
  const { model, play } = usePet(KEEPER_MODEL)
  const headTop = useMemo(() => headTopOf(model, KEEPER_SCALE), [model])
  const placedRef = useRef(false)
  // 나를 보고 멈춰 있다가(내가 다가옴, 대화) 계산된 자리로 돌아가는 중인지. 그 뒤에는 멀어도 뛰어 돌아간다.
  const returningRef = useRef(false)
  // 내가 곁에 있는지 (isNear). 매 프레임 바뀔 수 있어 ref에 둔다.
  const nearRef = useRef(false)
  // 내가 다가와 곁에 있는지 (인사하고 멈춰 나를 보는 중). 곁을 떠나면 풀린다.
  const engagedRef = useRef(false)
  // 앞 프레임의 내 자리. 내가 섬지기 쪽으로 걸어왔는지 재는 데 쓴다.
  const avatarBeforeRef = useRef<{ x: number; z: number } | null>(null)
  // 마지막으로 인사한 시각 (performance.now()). 아직 인사하지 않았으면 null.
  const greetedAtRef = useRef<number | null>(null)
  const greetingTimerRef = useRef<number | undefined>(undefined)
  // 머리 위에 띄운 인사. 곁에 들어올 때만 바뀌어서 매 프레임 다시 그리지 않는다.
  const [greeting, setGreeting] = useState<string | null>(null)

  useEffect(() => () => window.clearTimeout(greetingTimerRef.current), [])

  /** 인사 말풍선을 띄우고 GREETING_MS 뒤 지운다. 최근에 인사했으면 하지 않는다. */
  const greet = (now: number) => {
    const greetedAt = greetedAtRef.current
    if (greetedAt !== null && now - greetedAt < GREET_AGAIN_AFTER_MS) return
    greetedAtRef.current = now
    setGreeting(greetingFor(nickname))
    window.clearTimeout(greetingTimerRef.current)
    greetingTimerRef.current = window.setTimeout(() => setGreeting(null), GREETING_MS)
  }

  useFrame((_, rawDelta) => {
    const group = groupRef.current
    if (!group) return
    const delta = frameDelta(rawDelta)
    const pose = keeperPoseAt(serverNow() / 1000)

    // 처음 나타날 때는 걸어오지 않고 계산된 자리에 바로 선다.
    if (!placedRef.current) {
      placedRef.current = true
      group.position.set(pose.x, 0, pose.z)
      group.rotation.y = pose.facing
    }

    const avatar = avatarRef.current
    if (avatar) {
      const distance = Math.hypot(
        avatar.position.x - group.position.x,
        avatar.position.z - group.position.z,
      )
      nearRef.current = isNear(nearRef.current, distance)
      // 섬지기의 지금 자리를 기준으로 앞 프레임의 내 자리와 비교해서, 섬지기가 아니라 내가 움직여 가까워졌는지 본다.
      const before = avatarBeforeRef.current
      const approaching =
        before !== null &&
        distance <
          Math.hypot(before.x - group.position.x, before.z - group.position.z) - APPROACH_EPSILON
      if (!nearRef.current) {
        engagedRef.current = false
      } else if (!engagedRef.current && (approaching || isTalkingToKeeper())) {
        // 말을 건 것도 다가온 것으로 친다: 창을 닫은 뒤에도 곁에 있으면 계속 나를 본다.
        engagedRef.current = true
        if (approaching) greet(performance.now())
      }
      avatarBeforeRef.current = { x: avatar.position.x, z: avatar.position.z }
    }
    if ((isTalkingToKeeper() || engagedRef.current) && avatar) {
      const toAvatar = facingToward(
        avatar.position.x - group.position.x,
        avatar.position.z - group.position.z,
      )
      group.rotation.y = dampAngle(group.rotation.y, toAvatar, TURN_SMOOTHING, delta)
      play('IDLE')
      returningRef.current = true
      return
    }

    const dx = pose.x - group.position.x
    const dz = pose.z - group.position.z
    const gap = Math.hypot(dx, dz)
    if (gap > ON_PATH_DISTANCE && (returningRef.current || gap <= CATCH_UP_MAX_DISTANCE)) {
      // 계산된 자리로 뛰어가 따라잡는다 (내가 곁을 떠남, 대화를 마침, 서버 시각을 처음 받음). 멀리 벌어진 것은 아래에서 바로 맞춘다
      // (다른 아바타가 오래 멈췄다 오면 바로 맞추는 것과 같음).
      const step = Math.min(gap, CATCH_UP_SPEED * delta)
      group.position.x += (dx / gap) * step
      group.position.z += (dz / gap) * step
      group.rotation.y = dampAngle(group.rotation.y, facingToward(dx, dz), TURN_SMOOTHING, delta)
      play('RUN')
      return
    }

    returningRef.current = false
    group.position.x = pose.x
    group.position.z = pose.z
    group.rotation.y = dampAngle(group.rotation.y, pose.facing, TURN_SMOOTHING, delta)
    play(pose.walking ? 'WALK' : 'IDLE')
  })

  return (
    <>
      <group ref={groupRef}>
        <primitive object={model} scale={KEEPER_SCALE} />
        <Nameplate nickname="AI 섬지기" headTop={headTop} />
        <SpeechBubble text={greeting} headTop={headTop} />
      </group>
      <ProximitySensor
        id="keeper"
        center={groupRef}
        enterRadius={KEEPER_SENSOR.enterRadius}
        leaveRadius={KEEPER_SENSOR.leaveRadius}
        targetRef={avatarRef}
      />
    </>
  )
}
