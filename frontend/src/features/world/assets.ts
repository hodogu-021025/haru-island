import { useGLTF } from '@react-three/drei'
import { useLayoutEffect } from 'react'
import { Mesh, MeshStandardMaterial, type Object3D, type Texture } from 'three'

/**
 * 3D 모델 경로와 크기 기준.
 *
 * 장면은 1단위 = 1m로 쓴다 (다른 명세의 "반경 2m", "5m 안"이 화면에서도 같은 거리). Kenney 모델은 캐릭터 키가 약 0.9라서
 * 모두 2배로 키운다. 출처와 라이선스는 frontend/ASSETS.md.
 */
export const MODEL_SCALE = 2

const BASE = '/models/kenney-platformer'

export const MODELS = {
  character: `${BASE}/character-oobi.glb`,
  blockGrassLarge: `${BASE}/block-grass-large.glb`,
  tree: `${BASE}/tree.glb`,
  treePine: `${BASE}/tree-pine.glb`,
  flowers: `${BASE}/flowers.glb`,
  flowersTall: `${BASE}/flowers-tall.glb`,
  fenceStraight: `${BASE}/fence-straight.glb`,
  sign: `${BASE}/sign.glb`,
  rocks: `${BASE}/rocks.glb`,
  grass: `${BASE}/grass.glb`,
  mushrooms: `${BASE}/mushrooms.glb`,
} as const

export type ModelName = keyof typeof MODELS

/**
 * 모든 모델을 함께 받기 시작한다. 하나씩 받으면 모델이 차례로 튀어나온다 (React 19는 앞 형제가 멈추면 뒤 형제를 그리지 않아서,
 * 미리 받아 두지 않으면 모델마다 차례로 기다린다). 이미 받았거나 받는 중이면 아무것도 하지 않는다.
 *
 * 모듈 맨 위가 아니라 장면을 그릴 때 부른다: 맨 위에서 부르면 개발 화면만 쓰는 지금도 운영 빌드에 three.js가 통째로 들어간다.
 */
export function preloadModels() {
  for (const url of Object.values(MODELS)) {
    useGLTF.preload(url)
  }
}

/**
 * 이름이 같은 텍스처를 하나로 모아 두는 곳. 모든 GLB가 같은 Textures/colormap.png를 쓰지만 GLB마다 따로 읽어서, 합치지 않으면
 * 같은 그림이 GPU에 모델 수만큼(밉맵 포함 약 1.4MB씩) 올라간다.
 */
const sharedTextures = /* @__PURE__ */ new Map<string, Texture>()

/** scene 안 머티리얼의 텍스처를 sharedTextures의 것으로 바꾸고, 바꿔서 안 쓰게 된 텍스처는 버린다. 여러 번 불러도 결과가 같다. */
function shareTextures(scene: Object3D) {
  scene.traverse((child) => {
    if (!(child instanceof Mesh)) return
    for (const material of [child.material].flat()) {
      if (!(material instanceof MeshStandardMaterial) || !material.map?.name) continue
      const texture = material.map
      const shared = sharedTextures.get(texture.name)
      if (!shared) {
        sharedTextures.set(texture.name, texture)
      } else if (shared !== texture) {
        material.map = shared
        texture.dispose()
        // dispose는 GPU 쪽만 정리한다. 읽어 둔 그림(ImageBitmap)도 닫아야 메모리가 풀린다.
        if (texture.image instanceof ImageBitmap) texture.image.close()
      }
    }
  })
}

/**
 * 모델 하나 (useGLTF + 텍스처 합치기). 모델은 이 훅으로만 받는다.
 *
 * 그리기 전(레이아웃 effect)에 텍스처를 바꾸므로 버리는 텍스처는 GPU에 올라가지 않는다. useGLTF에 주소 배열을 넘기면 주소 하나씩
 * 받을 때와 캐시가 따로라 모델을 한 번 더 읽으니, 여기처럼 주소 하나씩 받는다.
 */
export function useModel(name: ModelName) {
  const gltf = useGLTF(MODELS[name])
  useLayoutEffect(() => shareTextures(gltf.scene), [gltf])
  return gltf
}
