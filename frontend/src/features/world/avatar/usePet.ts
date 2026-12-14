import { usePetModel, type PetName } from '../assets'
import { useAnimatedModel } from './useAnimatedModel'

/** 펫의 동작. 펫은 화면마다 따로 움직이므로 서버에 보내지 않는다 (specs/world.md "펫"). */
export type PetAnimState = 'IDLE' | 'WALK' | 'RUN'

/** 동작 → Kenney Cube Pets에 들어 있는 애니메이션 이름. 24종 모두 같은 이름을 쓴다. */
const ANIMATION_BY_STATE = {
  IDLE: 'idle',
  WALK: 'walk',
  RUN: 'run',
} as const satisfies Record<PetAnimState, string>

/** 펫 모델 하나와 동작 전환 함수. */
export function usePet(name: PetName) {
  const { scene, animations } = usePetModel(name)
  return useAnimatedModel<PetAnimState>(scene, animations, ANIMATION_BY_STATE, 'IDLE')
}
