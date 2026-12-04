import { Canvas } from '@react-three/fiber'
import { Suspense } from 'react'
import { preloadModels } from './assets'
import { CAMERA_OFFSET } from './camera/cameraOffset'
import { Ground, Props, Sea } from './terrain/Terrain'

preloadModels()

const SKY_COLOR = '#9fdcf7'

/**
 * 3D 섬 장면. 부모 요소의 크기를 가득 채운다.
 *
 * dpr은 1~1.5로 제한한다: 고해상도 화면(dpr 3)에서 그대로 그리면 픽셀 수가 4배가 되어 모바일에서 느려진다.
 */
export function IslandScene() {
  return (
    <Canvas
      shadows
      dpr={[1, 1.5]}
      camera={{
        position: [CAMERA_OFFSET.x, CAMERA_OFFSET.y, CAMERA_OFFSET.z],
        fov: 45,
        near: 0.1,
        far: 300,
      }}
      onCreated={({ camera }) => camera.lookAt(0, 0, 0)}
    >
      <color attach="background" args={[SKY_COLOR]} />
      <fog attach="fog" args={[SKY_COLOR, 40, 120]} />
      <hemisphereLight args={['#ffffff', '#6b8f4e', 1.2]} />
      <directionalLight
        position={[12, 24, 8]}
        intensity={2.4}
        castShadow
        shadow-mapSize={[2048, 2048]}
        shadow-camera-left={-18}
        shadow-camera-right={18}
        shadow-camera-top={18}
        shadow-camera-bottom={-18}
        shadow-bias={-0.0005}
      />
      <Suspense fallback={null}>
        <Ground />
        <Props />
      </Suspense>
      <Sea />
    </Canvas>
  )
}
