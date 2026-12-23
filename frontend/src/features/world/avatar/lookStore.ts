import { create } from 'zustand'
import { createJSONStorage, persist } from 'zustand/middleware'
import {
  characterFaceUrl,
  CHARACTERS,
  DEFAULT_CHARACTER,
  petPreviewUrl,
  PETS,
  type CharacterName,
  type PetName,
} from '../assets'

/** 내 아바타의 생김새: 캐릭터와 따라다니는 펫(없으면 null). */
export interface AvatarLook {
  character: CharacterName
  pet: PetName | null
}

/** 고르기 버튼에서 바꾼 쪽만 담은 값. 캐릭터를 바꾸면 character만, 펫을 바꾸면 pet만 있다. */
export type LookChange = Partial<AvatarLook>

interface LookState extends AvatarLook {
  change: (next: LookChange) => void
}

const STORAGE_KEY = 'haru-island:avatar-look'

function isCharacter(value: unknown): value is CharacterName {
  return typeof value === 'string' && (CHARACTERS as readonly string[]).includes(value)
}

function isPet(value: unknown): value is PetName {
  return typeof value === 'string' && (PETS as readonly string[]).includes(value)
}

/**
 * 서버에서 받은 아바타를 장면에서 쓸 수 있는 값으로 바꾼다. 서버 목록에는 있지만 이 화면에 아직 없는 모델(프론트가 더 오래된 배포)이면
 * 기본값을 쓴다.
 */
export function toAvatarLook(saved: { character: string; pet: string | null }): AvatarLook {
  return {
    character: isCharacter(saved.character) ? saved.character : DEFAULT_CHARACTER,
    pet: isPet(saved.pet) ? saved.pet : null,
  }
}

/** 캐릭터나 펫의 모델 이름으로 그림 주소를 찾는다. 이 화면에 아직 없는 모델이면 null. */
export function modelImageUrl(modelName: string): string | null {
  if (isCharacter(modelName)) return characterFaceUrl(modelName)
  return isPet(modelName) ? petPreviewUrl(modelName) : null
}

/** 모델 이름 하나를 바꿀 값으로 만든다. 이 화면에 아직 없는 모델이면 null. */
export function lookChangeFor(modelName: string): LookChange | null {
  if (isCharacter(modelName)) return { character: modelName }
  return isPet(modelName) ? { pet: modelName } : null
}

/**
 * 로그인하지 않았을 때의 캐릭터와 펫. 이 브라우저(localStorage)에 기억해서 새로고침해도 남는다. 저장된 값이 지금 목록에 없으면
 * (모델을 지웠거나 손으로 고친 값) 기본값으로 되돌린다.
 *
 * 로그인했을 때는 서버 값(내 정보 캐시)을 쓰고 여기에 복사하지 않는다 (CONVENTIONS 13, useServerLook). 그래서 토큰을 지우면 이
 * 브라우저에서 고른 값으로 돌아온다.
 */
// 아래 PURE 표시는 쓰이지 않으면 지워도 되는 호출이라고 번들러에 알린다. 개발 화면에서만 쓰는 동안 운영 빌드에서 빠진다.
export const useLookStore = /* @__PURE__ */ create<LookState>()(
  persist(
    (set) => ({
      character: DEFAULT_CHARACTER,
      pet: null,
      change: (next) => set(next),
    }),
    {
      name: STORAGE_KEY,
      storage: createJSONStorage(() => localStorage),
      partialize: ({ character, pet }) => ({ character, pet }),
      merge: (persisted, current) => {
        const saved = (persisted ?? {}) as Partial<Record<keyof AvatarLook, unknown>>
        return {
          ...current,
          character: isCharacter(saved.character) ? saved.character : current.character,
          pet: saved.pet === null ? null : isPet(saved.pet) ? saved.pet : current.pet,
        }
      },
    },
  ),
)
