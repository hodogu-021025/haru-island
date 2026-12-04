import { create } from 'zustand'
import type { StompNotice, StopReason } from './closeReason'

/**
 * STOMP 연결 상태. WebSocket으로 바뀌는 화면 상태라 Zustand에 둔다.
 *
 * - idle: 시작 전이거나 stopStomp()로 끔
 * - connecting: 처음 연결 중
 * - connected: 연결됨
 * - reconnecting: 끊겨서 다시 연결하는 중 (재발급 포함)
 * - stopped: 다시 연결하지 않음. 이유는 stopReason
 */
export type StompStatus = 'idle' | 'connecting' | 'connected' | 'reconnecting' | 'stopped'

export type StompState = {
  status: StompStatus
  /** status가 stopped일 때만 값이 있다. */
  stopReason: StopReason | null
  /** 연결은 유지되지만 화면에 알릴 일. 앱이 처리한 뒤 clearStompNotice()로 지운다. */
  notice: StompNotice | null
}

/** 화면에서 읽기만 한다 (예: useStompStatus((s) => s.status)). 값은 연결 관리만 바꾼다. */
export const useStompStatus = create<StompState>(() => ({
  status: 'idle',
  stopReason: null,
  notice: null,
}))

export function setStompStatus(status: Exclude<StompStatus, 'stopped'>): void {
  useStompStatus.setState({ status, stopReason: null })
}

export function setStompStopped(stopReason: StopReason): void {
  useStompStatus.setState({ status: 'stopped', stopReason })
}

export function setStompNotice(notice: StompNotice): void {
  useStompStatus.setState({ notice })
}

export function clearStompNotice(): void {
  useStompStatus.setState({ notice: null })
}
