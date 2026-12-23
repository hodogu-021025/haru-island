import { create } from 'zustand'
import type { StompNotice, StopReason } from './closeReason'

/**
 * STOMP 연결 상태. WebSocket으로 바뀌는 화면 상태라 Zustand에 둔다.
 *
 * - idle: 시작 전이거나 stopStomp()로 끔
 * - connecting: 처음 연결 중
 * - connected: 연결됨
 * - reconnecting: 끊겨서 다시 연결하는 중 (재발급, 멈춘 뒤 사용자가 다시 잇는 것 포함)
 * - stopped: 다시 연결하지 않음. 이유는 stopReason
 */
export type StompStatus = 'idle' | 'connecting' | 'connected' | 'reconnecting' | 'stopped'

export type StompState = {
  status: StompStatus
  /** status가 stopped일 때만 값이 있다. */
  stopReason: StopReason | null
  /** 연결은 유지되지만 화면에 알릴 일. 앱이 처리한 뒤 clearStompNotice()로 지운다. */
  notice: StompNotice | null
  /** notice가 ISLAND_ACCESS_REVOKED일 때 빠진 섬. 서버가 알려 주지 않았으면 null (지금 섬으로 본다). */
  noticeIslandId: number | null
  /**
   * 연결이 새로 맺어질 때마다 1씩 는다 (만료 전 교체 포함). 구독을 다시 건 뒤에 는다.
   * 끊긴 사이의 메시지는 받지 못하므로, 쓰는 쪽은 이 값이 바뀌면 섬 입장을 다시 보내거나 기록 API로 빈 곳을 채운다.
   * 교체 때는 status가 connected 그대로라 status로는 알 수 없다.
   */
  connectionId: number
}

/** 화면에서 읽기만 한다 (예: useStompStatus((s) => s.status)). 값은 연결 관리만 바꾼다. */
export const useStompStatus = create<StompState>(() => ({
  status: 'idle',
  stopReason: null,
  notice: null,
  noticeIslandId: null,
  connectionId: 0,
}))

export function setStompStatus(status: Exclude<StompStatus, 'stopped' | 'connected'>): void {
  useStompStatus.setState({ status, stopReason: null })
}

/** 연결이 새로 맺어졌다. */
export function setStompConnected(): void {
  useStompStatus.setState((state) => ({
    status: 'connected',
    stopReason: null,
    connectionId: state.connectionId + 1,
  }))
}

export function setStompStopped(stopReason: StopReason): void {
  useStompStatus.setState({ status: 'stopped', stopReason })
}

export function setStompNotice(notice: StompNotice, islandId?: number): void {
  useStompStatus.setState({ notice, noticeIslandId: islandId ?? null })
}

export function clearStompNotice(): void {
  useStompStatus.setState({ notice: null, noticeIslandId: null })
}
