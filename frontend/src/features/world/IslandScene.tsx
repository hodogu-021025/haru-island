import { Canvas } from '@react-three/fiber'
import { Suspense, useRef } from 'react'
import type { Group } from 'three'
import { preloadModels } from './assets'
import { MyAvatar } from './avatar/MyAvatar'
import { CAMERA_OFFSET } from './camera/cameraOffset'
import { FollowCamera } from './camera/FollowCamera'
import { useKeyboardInput } from './input/useKeyboardInput'
import { Ground, Props, Sea } from './terrain/Terrain'

const SKY_COLOR = '#9fdcf7'

/**
 * 3D 섬 장면. 부모 요소의 크기를 가득 채운다.
 *
 * dpr은 1~1.5로 제한한다: 고해상도 화면(dpr 3)에서 그대로 그리면 픽셀 수가 4배가 되어 모바일에서 느려진다.
 */
export function IslandScene() {
  preloadModels()
  const avatarRef = useRef<Group>(null)
  useKeyboardInput()

  return (
    <Canvas
      // three 0.187은 PCFSoftShadowMap(R3F의 shadows 기본값)을 없애고 PCF로 바꿔 쓰며 경고를 낸다. 처음부터 PCF로 지정한다.
      shadows="percentage"
      dpr={[1, 1.5]}
      camera={{
        position: [CAMERA_OFFSET.x, CAMERA_OFFSET.y, CAMERA_OFFSET.z],
        fov: 45,
        near: 0.1,
        far: 300,
      }}
    >
      <color attach="background" args={[SKY_COLOR]} />
      <fog attach="fog" args={[SKY_COLOR, 40, 120]} />
      <hemisphereLight args={['#ffffff', '#6b8f4e', 1.2]} />
      <directionalLight
        position={[12, 24, 8]}
        intensity={2.4}
        castShadow
        // 그림자 범위(±18m)에 1024면 한 칸이 약 3.5cm라 로우폴리에는 충분하다. 2048은 GPU 메모리만 4배(16MB) 쓴다.
        shadow-mapSize={[1024, 1024]}
        shadow-camera-left={-18}
        shadow-camera-right={18}
        shadow-camera-top={18}
        shadow-camera-bottom={-18}
        shadow-bias={-0.0005}
      />
      <Suspense fallback={null}>
        <Ground />
        <Props />
        <MyAvatar avatarRef={avatarRef} />
      </Suspense>
      <Sea />
      <FollowCamera targetRef={avatarRef} />
    </Canvas>
  )
}
