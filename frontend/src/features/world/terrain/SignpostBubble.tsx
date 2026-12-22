import { useFrame } from '@react-three/fiber'
import { useRef, useState, type RefObject } from 'react'
import type { Group } from 'three'
import { SpeechBubble } from '../avatar/SpeechBubble'
import { SIGNPOST, SIGNPOST_SENSOR } from './islandLayout'

/**
 * 표지판 꼭대기의 높이 (m). 모델(sign.glb)의 높이 0.6에 MODEL_SCALE 2를 곱한 값이다. 말풍선은 아바타 것과 같은 높이만큼(0.75m) 이 위에
 * 뜬다. 더 낮추면 표지판 바로 앞에 선 내 이름표를 가린다.
 */
const SIGNPOST_TOP = 1.2

/**
 * 표지판의 말풍선 (specs/world.md "표지판"). 내 아바타가 표지판 가까이에 있는 동안 지금 섬의 이름("하루의 섬")을 띄운다.
 * 표지판 모델은 다른 소품과 함께 그리고(Terrain의 Props), 여기서는 말풍선만 그린다.
 *
 * 내 화면에서만 뜬다 (서버로 보내지 않음). 누를 것이 없어서 `[F]` 안내 목록(interactionStore)에는 넣지 않고 거리를 직접 잰다.
 * 거리는 매 프레임 재지만 상태는 들어가고 나올 때만 바꾼다.
 *
 * @param avatarRef 내 아바타
 * @param islandName 지금 섬의 이름. 아직 모르면 null이고 말풍선을 띄우지 않는다
 */
export function SignpostBubble({
  avatarRef,
  islandName,
}: {
  avatarRef: RefObject<Group | null>
  islandName: string | null
}) {
  const nearRef = useRef(false)
  const [near, setNear] = useState(false)

  useFrame(() => {
    const avatar = avatarRef.current
    if (!avatar) return
    const distance = Math.hypot(avatar.position.x - SIGNPOST.x, avatar.position.z - SIGNPOST.z)
    const { enterRadius, leaveRadius } = SIGNPOST_SENSOR
    const isNear = distance <= (nearRef.current ? leaveRadius : enterRadius)
    if (isNear === nearRef.current) return
    nearRef.current = isNear
    setNear(isNear)
  })

  return (
    <group position={[SIGNPOST.x, 0, SIGNPOST.z]}>
      <SpeechBubble text={near ? islandName : null} headTop={SIGNPOST_TOP} />
    </group>
  )
}
