import { useFrame } from '@react-three/fiber'
import { useEffect, useRef, type RefObject } from 'react'
import type { Group, Object3D } from 'three'
import { enterSensor, leaveSensor, type InteractionId } from './interactionStore'

/** 센서의 가운데: 고정된 땅 위의 점, 또는 움직이는 물체(섬지기)의 ref. ref면 매 프레임 그 물체의 위치를 읽는다. */
type SensorCenter = { x: number; z: number } | RefObject<Object3D | null>

/**
 * 땅 위의 한 점(또는 움직이는 물체)을 중심으로 한 원형 센서. 대상(내 아바타)이 enterRadius 안에 들어오면 들어간 것으로, leaveRadius 밖으로 나가면
 * 나온 것으로 본다. 두 반지름을 달리 두어 경계에 서 있을 때 들어갔다 나왔다 하지 않게 한다.
 *
 * 매 프레임 거리만 재고(ref에서 읽음), 스토어는 들어가고 나올 때만 바꾼다. 아무것도 그리지 않는다.
 * 물리 엔진 없이 거리 계산으로 충분하다 (원 하나). 소품에 막히는 것도 같은 방식으로 islandLayout.ts의 canStandAt이 원·상자로 잰다.
 */
export function ProximitySensor({
  id,
  center,
  enterRadius,
  leaveRadius,
  targetRef,
}: {
  id: InteractionId
  center: SensorCenter
  enterRadius: number
  leaveRadius: number
  targetRef: RefObject<Group | null>
}) {
  const inside = useRef(false)

  useFrame(() => {
    const target = targetRef.current
    const at = 'current' in center ? center.current?.position : center
    if (!target || !at) return
    const distance = Math.hypot(target.position.x - at.x, target.position.z - at.z)
    if (!inside.current && distance <= enterRadius) {
      inside.current = true
      enterSensor(id)
    } else if (inside.current && distance > leaveRadius) {
      inside.current = false
      leaveSensor(id)
    }
  })

  // 장면이 사라지면(다른 화면으로 이동) 안내도 닫는다. 다시 붙으면(개발 중 다시 그리기) 처음부터 재서, 안에 서 있으면 다시 띄운다.
  useEffect(
    () => () => {
      inside.current = false
      leaveSensor(id)
    },
    [id],
  )

  return null
}
