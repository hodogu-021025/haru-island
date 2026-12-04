import { useGLTF } from '@react-three/drei'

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
  fenceCorner: `${BASE}/fence-corner.glb`,
  sign: `${BASE}/sign.glb`,
  rocks: `${BASE}/rocks.glb`,
  grass: `${BASE}/grass.glb`,
  mushrooms: `${BASE}/mushrooms.glb`,
} as const

export type ModelName = keyof typeof MODELS

/**
 * 모든 모델을 함께 받기 시작한다. 하나씩 받으면 모델이 차례로 튀어나온다. 이미 받았거나 받는 중이면 아무것도 하지 않는다.
 *
 * 모듈 맨 위가 아니라 장면을 그릴 때 부른다: 맨 위에서 부르면 개발 화면만 쓰는 지금도 운영 빌드에 three.js가 통째로 들어간다.
 */
export function preloadModels() {
  for (const url of Object.values(MODELS)) {
    useGLTF.preload(url)
  }
}
