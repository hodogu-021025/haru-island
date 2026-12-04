import { useFrame, useThree } from '@react-three/fiber'
import { useLayoutEffect, type RefObject } from 'react'
import type { Object3D } from 'three'
import { damp, MAX_FRAME_DELTA } from '../movement'
import { CAMERA_OFFSET } from './cameraOffset'

/** 카메라가 아바타를 따라가는 빠르기. 클수록 바로 붙고, 작을수록 늦게 따라온다. */
const FOLLOW_SMOOTHING = 6

/**
 * 고정 쿼터뷰 카메라. 각도는 처음에 한 번만 정하고 회전하지 않으며, 위치만 "아바타 위치 + CAMERA_OFFSET"을 부드럽게 따라간다.
 * 매 프레임 lookAt을 다시 부르면 따라가는 동안 각도가 조금씩 흔들려서 부르지 않는다.
 */
export function FollowCamera({ targetRef }: { targetRef: RefObject<Object3D | null> }) {
  const camera = useThree((state) => state.camera)

  useLayoutEffect(() => {
    const target = targetRef.current?.position ?? { x: 0, y: 0, z: 0 }
    camera.position.set(
      target.x + CAMERA_OFFSET.x,
      target.y + CAMERA_OFFSET.y,
      target.z + CAMERA_OFFSET.z,
    )
    camera.lookAt(target.x, target.y, target.z)
  }, [camera, targetRef])

  // 카메라는 useThree 값을 고치지 않고 useFrame이 넘겨주는 state에서 꺼내 쓴다 (react-hooks/immutability).
  useFrame(({ camera }, rawDelta) => {
    const target = targetRef.current
    if (!target) return
    const delta = Math.min(rawDelta, MAX_FRAME_DELTA)
    camera.position.x = damp(
      camera.position.x,
      target.position.x + CAMERA_OFFSET.x,
      FOLLOW_SMOOTHING,
      delta,
    )
    camera.position.y = damp(
      camera.position.y,
      target.position.y + CAMERA_OFFSET.y,
      FOLLOW_SMOOTHING,
      delta,
    )
    camera.position.z = damp(
      camera.position.z,
      target.position.z + CAMERA_OFFSET.z,
      FOLLOW_SMOOTHING,
      delta,
    )
  })

  return null
}
