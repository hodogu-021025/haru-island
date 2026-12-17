import { useFrame } from '@react-three/fiber'
import { useMemo, useRef, type RefObject } from 'react'
import type { Group } from 'three'
import { PET_SCALE, type PetName } from '../assets'
import { headTopOf } from '../avatar/headTop'
import { Nameplate } from '../avatar/Nameplate'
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

/**
 * AI 섬지기 NPC (specs/ai.md "섬지기 NPC"). 산책 경로(KEEPER_PATH)를 따라 늘 돌아다니고, 위치는 서버 시각으로 계산한다
 * (keeperPath.ts). 서버가 위치를 보내지 않아 섬원 모두 거의 같은 자리에서 본다.
 *
 * 둘레에 센서가 따라다녀서, 내 아바타가 다가가면 interactionStore의 nearby가 'keeper'가 된다 (안내와 AI 창 열기는 부르는 화면이 함).
 * 말을 걸어 AI 창을 연 동안(keeperTalk.ts)은 내 화면에서만 멈춰 나를 바라보고, 창이 닫히면 계산된 자리로 걸어 돌아간다.
 * 다른 사람 화면에서는 계속 걷는다. 섬지기는 막히지 않고, 내 아바타가 섬지기에게 막히거나 밀려 비켜선다 (keeperRef를 MyAvatar가 읽음).
 *
 * 좌표는 ref에 두고 매 프레임 직접 바꾼다 (CONVENTIONS: 매 프레임 바뀌는 값은 React 상태로 다루지 않음).
 */
export function IslandKeeper({
  avatarRef,
  keeperRef: groupRef,
}: {
  avatarRef: RefObject<Group | null>
  /** 섬지기의 group. 내 아바타가 이 자리로 섬지기에게 막히고 밀린다 */
  keeperRef: RefObject<Group | null>
}) {
  const { model, play } = usePet(KEEPER_MODEL)
  const headTop = useMemo(() => headTopOf(model, KEEPER_SCALE), [model])
  const placedRef = useRef(false)
  // 대화를 마치고 계산된 자리로 돌아가는 중인지. 대화 뒤에는 멀어도 뛰어 돌아간다.
  const returningRef = useRef(false)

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
    if (isTalkingToKeeper() && avatar) {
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
      // 계산된 자리로 뛰어가 따라잡는다 (대화를 마침, 서버 시각을 처음 받음). 멀리 벌어진 것은 아래에서 바로 맞춘다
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
