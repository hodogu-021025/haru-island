import { create } from 'zustand'
import type { MoveInput } from '../movement'

interface InputState {
  /** 지금 이동 입력. 키보드가 쓰고, 나중에 모바일 조이스틱도 같은 값에 쓴다. 아바타는 useFrame에서 getState()로 읽는다. */
  moveInput: MoveInput
  setMoveInput: (moveInput: MoveInput) => void
  /**
   * 화면 위에 창(캘린더 등)이 떠 있어서 아바타를 움직이지 않는 중인지. 켜지면 키보드 입력이 걷던 것을 멈추고 새 이동 키를 받지 않는다.
   * 나중의 조이스틱도 이 값을 본다.
   */
  blocked: boolean
}

export const STOPPED: MoveInput = { x: 0, y: 0 }

// 아래 PURE 표시는 쓰이지 않으면 지워도 되는 호출이라고 번들러에 알린다. 개발 화면에서만 쓰는 동안 운영 빌드에서 빠진다.
export const useInputStore = /* @__PURE__ */ create<InputState>((set) => ({
  moveInput: STOPPED,
  setMoveInput: (moveInput) => set({ moveInput }),
  blocked: false,
}))

/** 창을 열고 닫을 때 부른다. 켜면 걷던 아바타가 바로 멈춘다. */
export function setMovementBlocked(blocked: boolean): void {
  useInputStore.setState(blocked ? { blocked, moveInput: STOPPED } : { blocked })
}
