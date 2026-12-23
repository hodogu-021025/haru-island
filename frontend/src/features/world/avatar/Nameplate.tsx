import { Billboard, Text } from '@react-three/drei'
import { useFrame } from '@react-three/fiber'
import { Suspense, useMemo, useRef, useState } from 'react'
import { MathUtils, Shape, type Mesh, type MeshBasicMaterial } from 'three'
import { useIsSpeaking } from '@/features/media'
import { FONT_URL } from '../assets'

/** 글자 크기 (m). 평소에는 카메라가 늘 같은 거리(약 18m)에 있어서 화면에서도 늘 같은 크기로 보인다. */
const FONT_SIZE = 0.3
/**
 * 회의 구도에서 참여자 이름표에 곱하는 배율 (specs/world.md "회의 구도"). 카메라가 참여자 바로 뒤(3.5~6m)에 있어서, 그대로 두면
 * 평소보다 3~5배 크게 보여 그 뒤의 연설대와 발표자를 가린다. 이만큼 줄이면 화면에서 평소와 비슷한 크기가 된다.
 */
const AUDIENCE_SCALE = 0.35
/** 글자와 알약 가장자리 사이 (m). */
const PADDING_X = 0.16
const PADDING_Y = 0.05
/** 머리 꼭대기와 알약 아래쪽 사이 (m). */
const GAP_ABOVE_HEAD = 0.15

/** 아바타 고르기 창(AvatarPicker.module.css)과 같은 색: 흰색 92% 배경에 진한 글자. */
const TEXT_COLOR = '#1f2933'
const PILL_COLOR = '#ffffff'
const PILL_OPACITY = 0.92
/** 말하는 동안 알약을 두르는 테두리. 회의의 참석자 칸(WorldPage.module.css의 .tileSpeaking)과 같은 초록색이다. */
const SPEAKING_COLOR = '#22c55e'
/** 테두리 두께 (m) */
const SPEAKING_BORDER = 0.06
/** 테두리가 켜지고 꺼지는 빠르기 (클수록 빠름). 켜질 때는 바로, 꺼질 때는 천천히: 말 사이의 짧은 틈에 깜빡여 보이지 않게 한다. */
const SPEAKING_FADE_IN = 30
const SPEAKING_FADE_OUT = 6

/**
 * 장면의 다른 물체보다 나중에 그린다. 깊이 검사를 끈 것과 함께, 나무·울타리 뒤에 서도 이름표가 가리지 않는다.
 * 위에서 비스듬히 내려다보는 시점이라 이름표가 물체 앞에 보여도 어색하지 않다.
 */
const PILL_RENDER_ORDER = 10
const TEXT_RENDER_ORDER = 11

/** onSync가 넘겨 주는 troika Text 중 쓰는 부분. troika-three-text에는 타입이 없고 drei도 any로 넘긴다. */
type SyncedText = {
  /** 배치한 글자 덩어리의 경계 [minX, minY, maxX, maxY] (글자 크기 단위가 아니라 m). 배치 전에는 없다. */
  textRenderInfo?: { blockBounds: [number, number, number, number] }
}

type Bounds = { centerX: number; centerY: number; width: number; height: number }

/**
 * 아바타 머리 위의 닉네임 (specs/chat.md "말풍선·이름표 렌더링 성능").
 *
 * DOM(drei Html)이 아니라 WebGL 글자(drei Text)로 그리고, Billboard로 늘 카메라를 보게 한다. 아바타 group 안에 두면 아바타를
 * 따라 움직이고, 아바타가 돌아도 이름표는 돌지 않는다.
 *
 * 글꼴을 받는 동안 Text가 멈추므로(Suspense) 이 안에서 따로 기다린다: 이름표 때문에 아바타가 늦게 나오지 않게 한다.
 * 말풍선은 이 이름표 위에 띄운다.
 *
 * @param nickname 보여 줄 닉네임 (2~12자라 줄을 바꾸지 않는다)
 * @param headTop 아바타 기준점(발)에서 머리 꼭대기까지 (m). headTop.ts의 headTopOf로 구한다
 * @param speaker 이 사람이 말하는 동안 초록 테두리를 두른다 (나는 'me'). 말하지 않는 것(AI 섬지기)은 넣지 않는다
 * @param audience 내 화면이 회의 구도이고 이 사람이 참여자인지. 그러면 작게 그린다 (AUDIENCE_SCALE)
 */
export function Nameplate({
  nickname,
  headTop,
  speaker,
  audience = false,
}: {
  nickname: string
  headTop: number
  speaker?: number | 'me'
  audience?: boolean
}) {
  const [bounds, setBounds] = useState<Bounds | null>(null)

  // 글자를 배치한 뒤(onSync) 실제 글자 폭을 받아 알약 크기를 맞춘다. troika의 Text에는 글자 뒤 배경 기능이 없다.
  const onSync = (text: SyncedText) => {
    const box = text.textRenderInfo?.blockBounds
    if (!box) return
    const [minX, minY, maxX, maxY] = box
    const next = {
      centerX: (minX + maxX) / 2,
      centerY: (minY + maxY) / 2,
      width: maxX - minX,
      height: maxY - minY,
    }
    // onSync는 그릴 때마다 불린다. 같은 크기로 상태를 바꾸면 다시 그리기가 끝없이 돈다.
    setBounds((prev) => (prev && sameBounds(prev, next) ? prev : next))
  }

  const pillHeight = (bounds?.height ?? FONT_SIZE) + PADDING_Y * 2
  const scale = audience ? AUDIENCE_SCALE : 1

  return (
    <Billboard position={[0, headTop + (GAP_ABOVE_HEAD + pillHeight / 2) * scale, 0]} scale={scale}>
      <Suspense fallback={null}>
        {bounds && (
          <Pill
            x={bounds.centerX}
            y={bounds.centerY}
            width={bounds.width + PADDING_X * 2}
            height={pillHeight}
          />
        )}
        {bounds && speaker !== undefined && (
          <SpeakingBorder
            speaker={speaker}
            x={bounds.centerX}
            y={bounds.centerY}
            width={bounds.width + PADDING_X * 2}
            height={pillHeight}
          />
        )}
        <Text
          font={FONT_URL}
          fontSize={FONT_SIZE}
          color={TEXT_COLOR}
          renderOrder={TEXT_RENDER_ORDER}
          onSync={onSync}
        >
          {nickname}
          <meshBasicMaterial depthTest={false} depthWrite={false} toneMapped={false} />
        </Text>
      </Suspense>
    </Billboard>
  )
}

/** 양 끝이 반원인 알약 모양 판. */
function Pill({ x, y, width, height }: { x: number; y: number; width: number; height: number }) {
  const shape = useMemo(() => pillShape(width, height), [width, height])
  return (
    <mesh position={[x, y, 0]} renderOrder={PILL_RENDER_ORDER}>
      <shapeGeometry args={[shape, 12]} />
      <meshBasicMaterial
        color={PILL_COLOR}
        transparent
        opacity={PILL_OPACITY}
        depthTest={false}
        depthWrite={false}
        toneMapped={false}
      />
    </mesh>
  )
}

/**
 * 말하는 동안 알약 바깥을 두르는 초록 테두리 (specs/world.md "받는 쪽"의 이름표). 알약이 조금 비쳐서, 뒤에 큰 알약을 깔지 않고 가운데를 뚫는다.
 * 말하지 않는 동안에는 그리지 않는다.
 */
function SpeakingBorder({
  speaker,
  x,
  y,
  width,
  height,
}: {
  speaker: number | 'me'
  x: number
  y: number
  width: number
  height: number
}) {
  const speaking = useIsSpeaking(speaker)
  const meshRef = useRef<Mesh>(null)
  const materialRef = useRef<MeshBasicMaterial>(null)
  const shape = useMemo(() => {
    const border = pillShape(width + SPEAKING_BORDER * 2, height + SPEAKING_BORDER * 2)
    border.holes.push(pillShape(width, height))
    return border
  }, [width, height])

  useFrame((_, delta) => {
    const mesh = meshRef.current
    const material = materialRef.current
    if (!mesh || !material || (!speaking && !mesh.visible)) return
    material.opacity = MathUtils.damp(
      material.opacity,
      speaking ? 1 : 0,
      speaking ? SPEAKING_FADE_IN : SPEAKING_FADE_OUT,
      delta,
    )
    mesh.visible = speaking || material.opacity > 0.01
  })

  return (
    <mesh ref={meshRef} position={[x, y, 0]} renderOrder={PILL_RENDER_ORDER} visible={false}>
      <shapeGeometry args={[shape, 12]} />
      <meshBasicMaterial
        ref={materialRef}
        color={SPEAKING_COLOR}
        transparent
        opacity={0}
        depthTest={false}
        depthWrite={false}
        toneMapped={false}
      />
    </mesh>
  )
}

function pillShape(width: number, height: number): Shape {
  const radius = height / 2
  // 글자가 아주 짧아도 원보다 좁아지지 않게 한다.
  const straight = Math.max(width / 2 - radius, 0)
  const shape = new Shape()
  shape.moveTo(-straight, -radius)
  shape.lineTo(straight, -radius)
  shape.absarc(straight, 0, radius, -Math.PI / 2, Math.PI / 2, false)
  shape.lineTo(-straight, radius)
  shape.absarc(-straight, 0, radius, Math.PI / 2, (Math.PI * 3) / 2, false)
  return shape
}

const SAME_EPSILON = 1e-4

function sameBounds(a: Bounds, b: Bounds): boolean {
  return (
    Math.abs(a.centerX - b.centerX) < SAME_EPSILON &&
    Math.abs(a.centerY - b.centerY) < SAME_EPSILON &&
    Math.abs(a.width - b.width) < SAME_EPSILON &&
    Math.abs(a.height - b.height) < SAME_EPSILON
  )
}
