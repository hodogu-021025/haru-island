import { useGLTF } from '@react-three/drei'
import { useLayoutEffect } from 'react'
import { Mesh, MeshStandardMaterial, type Object3D, type Texture } from 'three'
import { configureTextBuilder } from 'troika-three-text'

/*
 * 3D 모델 경로와 크기 기준. 출처와 라이선스는 frontend/ASSETS.md.
 *
 * 장면은 1단위 = 1m로 쓴다 (다른 명세의 "반경 2m", "5m 안"이 화면에서도 같은 거리).
 */

/** 지형 모델(Kenney Platformer Kit) 배율. 블록 하나가 2×2m가 되도록 2배로 키운다. */
export const MODEL_SCALE = 2

/**
 * 캐릭터(Kenney Mini Characters) 배율. 원래 키가 0.66~0.84(가운데 약 0.72)라서 2.5배로 키우면 약 1.8m가 된다 (specs/world.md).
 * 지형과 키트가 달라 원래 크기가 달라서 배율을 따로 둔다.
 */
export const CHARACTER_SCALE = 2.5

/**
 * 펫(Kenney Cube Pets) 배율. 원래 키가 1.4~2.0(가운데 약 1.6)이라서 0.4배로 줄이면 약 0.65m, 캐릭터(약 1.8m)의 허리 아래가 된다.
 */
export const PET_SCALE = 0.4

/**
 * 장면 안 글자(이름표, 게시판)의 글꼴. 한글이 들어 있어야 한다: troika(drei Text) 기본 글꼴에는 한글이 없어 네모 칸으로 깨진다.
 *
 * 닉네임에는 완성형 한글 11,172자가 모두 올 수 있지만, 전부 담은 글꼴은 1.1MB라서 둘로 나눴다.
 * - FONT_URL: 영문·숫자와 자주 쓰는 한글 2,350자(KS X 1001). 약 207KB. 장면 글자는 이 글꼴로 그린다.
 * - REST_FONT_URL: 나머지 한글 8,822자. 약 706KB. 앞 글꼴에 없는 글자가 든 닉네임이 나올 때만 받는다.
 * troika는 글자마다 Text의 font를 먼저 보고, 없으면 defaultFontURL을 받아 찾는다.
 * 출처와 라이선스, 다시 만드는 법은 frontend/ASSETS.md. woff2가 아니라 woff다: troika 0.52는 woff2를 읽지 못한다.
 */
export const FONT_URL = '/fonts/nameplate-common.woff'
const REST_FONT_URL = '/fonts/nameplate-rest.woff'

// 모든 Text가 함께 쓰는 설정이라, 장면의 글자를 처음 그리기 전(이 모듈을 읽을 때) 한 번 정한다.
configureTextBuilder({ defaultFontURL: REST_FONT_URL })

const TERRAIN_BASE = '/models/kenney-platformer'
const CHARACTER_BASE = '/models/kenney-mini-characters'
const PET_BASE = '/models/kenney-cube-pets'
/** 펫 고르기 화면에 보여 줄 키트의 미리보기 그림. */
const PET_PREVIEW_BASE = '/images/kenney-cube-pets'
/** 캐릭터 얼굴 그림. 키트의 캐릭터 모델을 정면에서 찍어 만들었다 (192px, 배경 투명). 캐릭터를 더하면 그림도 함께 넣는다. */
const CHARACTER_FACE_BASE = '/images/kenney-mini-characters'

const MODELS = {
  blockGrassLarge: `${TERRAIN_BASE}/block-grass-large.glb`,
  tree: `${TERRAIN_BASE}/tree.glb`,
  treePine: `${TERRAIN_BASE}/tree-pine.glb`,
  flowers: `${TERRAIN_BASE}/flowers.glb`,
  flowersTall: `${TERRAIN_BASE}/flowers-tall.glb`,
  fenceStraight: `${TERRAIN_BASE}/fence-straight.glb`,
  sign: `${TERRAIN_BASE}/sign.glb`,
  rocks: `${TERRAIN_BASE}/rocks.glb`,
  grass: `${TERRAIN_BASE}/grass.glb`,
  mushrooms: `${TERRAIN_BASE}/mushrooms.glb`,
} as const

export type ModelName = keyof typeof MODELS

/**
 * 아바타로 쓸 수 있는 캐릭터. 모두 같은 뼈대와 애니메이션(idle, walk 등)을 가져서 어느 것이든 같은 코드로 움직인다.
 * 다른 사람 아바타와 아바타 꾸미기(specs/shop.md)에서 고를 수 있게 키트의 캐릭터를 모두 넣어 두었다.
 */
export const CHARACTERS = [
  'character-male-a',
  'character-male-b',
  'character-male-c',
  'character-male-d',
  'character-male-e',
  'character-male-f',
  'character-male-g',
  'character-female-a',
  'character-female-b',
  'character-female-c',
  'character-female-d',
  'character-female-e',
  'character-female-f',
  'character-alien',
  'character-knight',
  'character-raider',
  'character-robot',
  'character-soldier',
  'character-worker',
  'character-zombie',
] as const

export type CharacterName = (typeof CHARACTERS)[number]

/** 고른 캐릭터가 없을 때 쓰는 기본 캐릭터. */
export const DEFAULT_CHARACTER: CharacterName = 'character-male-a'

/** 뽑지 않아도 누구나 쓰는 캐릭터. 나머지와 모든 펫은 상점에서 뽑아야 쓴다. 서버의 AvatarCatalog.FREE_CHARACTERS와 같아야 한다. */
export const FREE_CHARACTERS: readonly CharacterName[] = [DEFAULT_CHARACTER, 'character-female-a']

function characterUrl(name: CharacterName): string {
  return `${CHARACTER_BASE}/${name}.glb`
}

/**
 * 캐릭터를 따라다니는 펫. 모두 같은 이름의 애니메이션(idle, walk, run 등)을 가져서 어느 것이든 같은 코드로 움직인다.
 * 서버가 받는 이름 목록(auth의 AvatarCatalog)과 같아야 한다. 펫을 늘리면 둘을 함께 고치고, 뽑기에서
 * 나올 아이템도 마이그레이션으로 넣는다 (specs/shop.md "캐릭터·펫 뽑기").
 */
export const PETS = [
  'animal-dog',
  'animal-cat',
  'animal-bunny',
  'animal-panda',
  'animal-penguin',
  'animal-fox',
  'animal-bee',
  'animal-chick',
  'animal-pig',
  'animal-cow',
  'animal-koala',
  'animal-polar',
  'animal-lion',
  'animal-tiger',
  'animal-monkey',
  'animal-elephant',
  'animal-giraffe',
  'animal-deer',
  'animal-beaver',
  'animal-hog',
  'animal-parrot',
  'animal-crab',
  'animal-fish',
  'animal-caterpillar',
] as const

export type PetName = (typeof PETS)[number]

function petUrl(name: PetName): string {
  return `${PET_BASE}/${name}.glb`
}

/** 펫 고르기 화면의 미리보기 그림 주소. */
export function petPreviewUrl(name: PetName): string {
  return `${PET_PREVIEW_BASE}/${name}.png`
}

/**
 * AI 섬지기의 얼굴 그림 주소 (오른쪽 아래의 AI 버튼). 섬지기 모델(keeper/IslandKeeper의 KEEPER_MODEL)을 정면에서 찍어 만들었다
 * (192px, 배경 투명). 섬지기 모델을 바꾸면 이 그림도 바꾼다.
 */
export const KEEPER_FACE_URL = `${PET_PREVIEW_BASE}/animal-bunny-face.png`

/** 캐릭터의 얼굴 그림 주소 (회의 대기 화면의 얼굴 칸). */
export function characterFaceUrl(name: CharacterName): string {
  return `${CHARACTER_FACE_BASE}/${name}.png`
}

/**
 * 지형 모델과 내 캐릭터·펫을 함께 받기 시작한다. 하나씩 받으면 모델이 차례로 튀어나온다 (React 19는 앞 형제가 멈추면 뒤 형제를
 * 그리지 않아서, 미리 받아 두지 않으면 모델마다 차례로 기다린다). 이미 받았거나 받는 중이면 아무것도 하지 않는다.
 *
 * 캐릭터 20종(약 5MB)과 펫 24종(약 3MB)을 모두 받지는 않는다. 다른 캐릭터와 펫은 고를 때 받는다.
 *
 * 모듈 맨 위가 아니라 장면을 그릴 때 부른다: 맨 위에서 부르면 개발 화면만 쓰는 지금도 운영 빌드에 three.js가 통째로 들어간다.
 */
export function preloadModels(look: { character: CharacterName; pet: PetName | null }) {
  const urls = [...Object.values(MODELS), characterUrl(look.character)]
  if (look.pet) urls.push(petUrl(look.pet))
  for (const url of urls) {
    useGLTF.preload(url)
  }
}

/**
 * 같은 텍스처를 하나로 모아 두는 곳. 한 키트의 GLB는 모두 같은 Textures/colormap.png를 쓰지만 GLB마다 따로 읽어서, 합치지 않으면
 * 같은 그림이 GPU에 모델 수만큼(밉맵 포함 약 1.4MB씩) 올라간다.
 *
 * 키는 "키트 폴더 + 텍스처 이름"이다. 세 키트 모두 텍스처 이름이 colormap이지만 그림이 달라서, 이름만으로 합치면 캐릭터가 지형의
 * 색표로 칠해진다.
 */
const sharedTextures = /* @__PURE__ */ new Map<string, Texture>()

/** scene 안 머티리얼의 텍스처를 같은 키트의 것으로 바꾸고, 바꿔서 안 쓰게 된 텍스처는 버린다. 여러 번 불러도 결과가 같다. */
function shareTextures(scene: Object3D, kit: string) {
  scene.traverse((child) => {
    if (!(child instanceof Mesh)) return
    for (const material of [child.material].flat()) {
      if (!(material instanceof MeshStandardMaterial) || !material.map?.name) continue
      const texture = material.map
      const key = `${kit}/${texture.name}`
      const shared = sharedTextures.get(key)
      if (!shared) {
        sharedTextures.set(key, texture)
      } else if (shared !== texture) {
        material.map = shared
        texture.dispose()
        // dispose는 GPU 쪽만 정리한다. 읽어 둔 그림(ImageBitmap)도 닫아야 메모리가 풀린다.
        if (texture.image instanceof ImageBitmap) texture.image.close()
      }
    }
  })
}

/** 모델 주소의 폴더(키트). 텍스처를 키트별로 합칠 때 쓴다. */
function kitOf(url: string): string {
  return url.slice(0, url.lastIndexOf('/'))
}

/**
 * 주소 하나의 모델 (useGLTF + 텍스처 합치기).
 *
 * 그리기 전(레이아웃 effect)에 텍스처를 바꾸므로 버리는 텍스처는 GPU에 올라가지 않는다. useGLTF에 주소 배열을 넘기면 주소 하나씩
 * 받을 때와 캐시가 따로라 모델을 한 번 더 읽으니, 여기처럼 주소 하나씩 받는다.
 */
function useSharedGltf(url: string) {
  const gltf = useGLTF(url)
  useLayoutEffect(() => shareTextures(gltf.scene, kitOf(url)), [gltf, url])
  return gltf
}

/** 지형 모델 하나. 지형 모델은 이 훅으로만 받는다. */
export function useModel(name: ModelName) {
  return useSharedGltf(MODELS[name])
}

/** 캐릭터 모델 하나. 캐릭터는 이 훅으로만 받는다. */
export function useCharacterModel(name: CharacterName) {
  return useSharedGltf(characterUrl(name))
}

/** 펫 모델 하나. 펫은 이 훅으로만 받는다. */
export function usePetModel(name: PetName) {
  return useSharedGltf(petUrl(name))
}
