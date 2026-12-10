import { DEFAULT_CHARACTER, useCharacterModel, type CharacterName } from '../assets'
import { useAnimatedModel } from './useAnimatedModel'

/**
 * 아바타의 동작. 이동 동기화 메시지의 animState와 같은 값이다 (specs/world.md). 동작을 늘리면 여기와 ANIMATION_BY_STATE에 함께 추가한다.
 */
export type AnimState = 'IDLE' | 'WALK' | 'JUMP'

/** animState → Kenney Mini Characters에 들어 있는 애니메이션 이름. 20종 모두 같은 이름을 쓴다. */
const ANIMATION_BY_STATE = {
  IDLE: 'idle',
  WALK: 'walk',
  JUMP: 'jump',
} as const satisfies Record<AnimState, string>

/**
 * 캐릭터 모델 하나와 동작 전환 함수. 다른 사람 아바타를 여러 명 띄울 때도 이 훅을 그대로 쓰고, 사람마다 다른 캐릭터를 넘긴다.
 */
export function useCharacter(name: CharacterName = DEFAULT_CHARACTER) {
  const { scene, animations } = useCharacterModel(name)
  return useAnimatedModel<AnimState>(scene, animations, ANIMATION_BY_STATE, 'IDLE')
}
