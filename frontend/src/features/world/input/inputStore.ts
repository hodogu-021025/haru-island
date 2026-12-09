import { create } from 'zustand'
import type { MoveInput } from '../movement'

interface InputState {
  /** 지금 이동 입력. 키보드가 쓰고, 나중에 모바일 조이스틱도 같은 값에 쓴다. 아바타는 useFrame에서 getState()로 읽는다. */
  moveInput: MoveInput
  setMoveInput: (moveInput: MoveInput) => void
  /**
   * WorldPage가 띄운 창(캘린더, AI 섬지기)이 떠 있어서 아바타를 움직이지 않는 중인지. 켜지면 키보드 입력이 걷던 것을 멈춘다.
   * 다른 기능의 창까지 함께 보려면 이 값 대신 isWindowOpen()을 쓴다 (키보드, 나중의 조이스틱).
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

/**
 * 3D 위에 창이 떠 있는지. 떠 있으면 아바타 이동과 3D 키(게시판 앞 F 등)를 쉰다.
 *
 * - WorldPage가 띄운 창(캘린더, AI 섬지기)은 setMovementBlocked로 알린다.
 * - 그 밖의 창(상점, 설정, 알림 등)은 `role="dialog"`와 `aria-modal="true"`만 달면 된다 (CONVENTIONS "3D 연동 지점").
 *   그래서 창을 만드는 담당이 3D 코드를 몰라도 된다.
 */
export function isWindowOpen(): boolean {
  return useInputStore.getState().blocked || document.querySelector('[aria-modal="true"]') !== null
}

/** 창을 열고 닫을 때 부른다. 켜면 걷던 아바타가 바로 멈춘다. */
export function setMovementBlocked(blocked: boolean): void {
  useInputStore.setState(blocked ? { blocked, moveInput: STOPPED } : { blocked })
}
