import { create } from 'zustand'
import type { MoveInput } from '../movement'

interface InputState {
  /** 지금 이동 입력. 키보드가 쓰고, 나중에 모바일 조이스틱도 같은 값에 쓴다. 아바타는 useFrame에서 getState()로 읽는다. */
  moveInput: MoveInput
  setMoveInput: (moveInput: MoveInput) => void
}

export const STOPPED: MoveInput = { x: 0, y: 0 }

// @__PURE__: 개발 화면에서만 쓰는 동안 운영 빌드에서 빠지도록, 쓰이지 않으면 지워도 되는 호출이라고 번들러에 알린다.
export const useInputStore = /* @__PURE__ */ create<InputState>((set) => ({
  moveInput: STOPPED,
  setMoveInput: (moveInput) => set({ moveInput }),
}))
