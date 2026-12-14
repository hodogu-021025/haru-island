import { useEffect } from 'react'
import { create } from 'zustand'
import { startStomp, useStompStatus, type StopReason } from '@/shared/ws'
import { refresh, signOutByOtherDevice, stompAuth, useSession } from './session'

/*
 * 앱의 실시간 연결(STOMP)을 잇고, 로그인이 끝나서 끊긴 경우를 처리한다 (specs/auth.md "실시간 연결", specs/world.md 연결 종료 사유 코드).
 *
 * - 섬 화면에 들어올 때 시작한다 (useRealtimeConnection). 사용자당 연결이 하나라서, 관리자 화면만 연 탭이 연결하면 섬을 연 다른 탭이
 *   "다른 탭에서 접속 중"으로 밀려나기 때문이다. 섬 화면을 떠나도 끊지 않는다. 끊는 곳은 로그아웃(session.ts signOut) 한 곳이다.
 * - 스스로 멈춘 연결(다른 탭, 관리자 강제 종료 등)은 섬 화면에 다시 들어와도 저절로 잇지 않는다. 사용자가 [이 탭에서 계속하기]·[다시 연결]을
 *   눌러야 잇는다 (reconnectRealtime).
 * - 로그인이 끝나서 끊기면(4002·4005, 정지 4007) 재발급을 한 번 불러 서버의 이유대로 로그아웃시킨다. 끊김 신호에는 정지 기한이 없지만
 *   재발급의 403은 기한이 든 문구를 준다. 다른 기기 로그인(4004)은 재발급에 맡기면 "로그인이 끝났어요"로만 나와 따로 안내한다.
 * - 개발용 화면(/dev/...)은 넣은 토큰으로 따로 연결하므로, 앱이 시작한 연결일 때만 반응한다.
 */

type RealtimeState = {
  /** 끊긴 뒤 로그인이 아직 유효한지 재발급으로 확인하는 중. 섬 화면은 그동안 "끊겼어요" 대신 다시 연결하는 중으로 보여 준다. */
  checking: boolean
}

const useRealtimeState = /* @__PURE__ */ create<RealtimeState>()(() => ({ checking: false }))

/** 지금 연결을 앱이 시작했는지. 로그아웃이나 개발용 화면이 끊으면(idle) 풀린다. */
let ownedByApp = false
/**
 * 재발급이 성공해 다시 이었는데, 연결되기 전에 또 로그인 문제로 멈췄는지. 그러면 더 잇지 않고 [다시 연결]을 보여 준다
 * (errors.md: 재발급 뒤 다시 시도는 한 번만).
 */
let retriedAfterRefresh = false

function open(): void {
  ownedByApp = true
  startStomp(stompAuth)
}

/** 섬 화면에서 부른다: 로그인한 상태면 실시간 연결을 시작한다. 이미 연결 중이거나 스스로 멈춘 상태면 그대로 둔다. */
export function useRealtimeConnection(): void {
  const signedIn = useSession((state) => state.status === 'authenticated')
  useEffect(() => {
    if (signedIn && useStompStatus.getState().status === 'idle') open()
  }, [signedIn])
}

/** 멈춘 연결을 사용자가 다시 잇는다 ([이 탭에서 계속하기], [다시 연결]). 다른 탭이 쓰던 연결은 그 탭 쪽이 밀려난다. */
export function reconnectRealtime(): void {
  if (useSession.getState().status !== 'authenticated') return
  if (useStompStatus.getState().status !== 'stopped') return
  retriedAfterRefresh = false
  open()
}

/** 끊긴 뒤 로그인을 확인하는 중인지 (섬 화면 안내용). */
export function useRealtimeChecking(): boolean {
  return useRealtimeState((state) => state.checking)
}

function recheckLogin(): void {
  useRealtimeState.setState({ checking: true })
  refresh()
    .then((token) => {
      // null이면 재발급이 이미 서버의 이유대로 로그아웃시키고 로그인 화면 안내를 정했다.
      if (!token || retriedAfterRefresh) return
      retriedAfterRefresh = true
      open()
    })
    .catch(() => {
      // 응답을 받지 못했거나(네트워크) 로그아웃하는 중이다. 로그인은 그대로 두고, 섬 화면이 [다시 연결]을 보여 준다.
    })
    .finally(() => useRealtimeState.setState({ checking: false }))
}

function onStopped(reason: StopReason | null): void {
  switch (reason) {
    case 'LOGIN_REQUIRED':
    case 'ACCOUNT_SUSPENDED':
      recheckLogin()
      return
    case 'OTHER_DEVICE_LOGIN':
      signOutByOtherDevice()
      return
    default:
      // 다른 탭, 관리자 강제 종료, 연결 실패는 로그인과 상관없다. 섬 화면이 안내한다.
      return
  }
}

let watching = false

/** 앱이 뜰 때 한 번: 앱이 시작한 연결이 멈추면 이유에 따라 로그인을 정리한다. 관리자 화면으로 옮겨 간 뒤에 끊겨도 처리되게 앱 전체에서 본다. */
export function watchRealtimeSession(): void {
  if (watching) return
  watching = true
  useStompStatus.subscribe((state, previous) => {
    if (state.status === previous.status) return
    if (state.status === 'idle') {
      ownedByApp = false
      return
    }
    if (state.status === 'connected') {
      retriedAfterRefresh = false
      return
    }
    if (state.status === 'stopped' && ownedByApp) onStopped(state.stopReason)
  })
}
