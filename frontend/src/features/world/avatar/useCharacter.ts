import { useAnimations } from '@react-three/drei'
import { useEffect, useMemo, useRef } from 'react'
import { Mesh, type Object3D } from 'three'
import { clone as cloneSkinned } from 'three/examples/jsm/utils/SkeletonUtils.js'
import { DEFAULT_CHARACTER, useCharacterModel, type CharacterName } from '../assets'

/**
 * 아바타의 동작. 이동 동기화 메시지의 animState와 같은 값이다 (specs/world.md). 동작을 늘리면 여기와 ANIMATION_BY_STATE에 함께 추가한다.
 */
export type AnimState = 'IDLE' | 'WALK'

/** animState → Kenney Mini Characters에 들어 있는 애니메이션 이름. 20종 모두 같은 이름을 쓴다. */
const ANIMATION_BY_STATE = {
  IDLE: 'idle',
  WALK: 'walk',
} as const satisfies Record<AnimState, string>

/** 동작이 바뀔 때 앞뒤 애니메이션을 섞는 시간 (초). */
const CROSSFADE_SECONDS = 0.2

/**
 * 캐릭터 모델 하나와 동작 전환 함수.
 *
 * 뼈대가 있는 모델은 scene을 그대로 여러 번 쓰면 한 명만 보여서, 부를 때마다 SkeletonUtils로 복제한다. 다른 사람 아바타를 여러 명
 * 띄울 때도 이 훅을 그대로 쓰고, 사람마다 다른 캐릭터를 넘긴다.
 */
export function useCharacter(name: CharacterName = DEFAULT_CHARACTER) {
  const { scene, animations } = useCharacterModel(name)
  const model = useMemo(() => {
    const copy: Object3D = cloneSkinned(scene)
    copy.traverse((child) => {
      if (child instanceof Mesh) {
        child.castShadow = true
      }
    })
    return copy
  }, [scene])
  const { actions } = useAnimations(animations, model)
  const playingRef = useRef<AnimState | null>(null)

  /** 동작을 바꾼다. 같은 동작이면 아무것도 하지 않으므로 매 프레임 불러도 된다. */
  const play = useMemo(
    () => (state: AnimState) => {
      const playing = playingRef.current
      if (playing === state) return
      const next = actions[ANIMATION_BY_STATE[state]]
      const previous = playing ? actions[ANIMATION_BY_STATE[playing]] : null
      next?.reset().fadeIn(CROSSFADE_SECONDS).play()
      previous?.fadeOut(CROSSFADE_SECONDS)
      playingRef.current = state
    },
    [actions],
  )

  useEffect(() => {
    play('IDLE')
    return () => {
      playingRef.current = null
    }
  }, [play])

  return { model, play }
}
