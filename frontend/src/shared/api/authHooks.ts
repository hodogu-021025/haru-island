/**
 * API 클라이언트가 로그인 기능에게서 받는 방법. 토큰 보관과 재발급은 로그인 기능(features/auth)의 일이라 여기서는 자리만 둔다
 * (CONVENTIONS "패키지와 기능끼리 부르는 방법": shared는 기능을 모른다). 앱이 뜰 때 로그인 기능이 configureAuth로 채운다.
 */
export type AuthHooks = {
  /** 지금 메모리에 있는 Access Token. 로그인하지 않았으면 null */
  getAccessToken: () => string | null
  /**
   * 재발급. 진행 중인 재발급이 있으면 새로 보내지 않고 그 결과를 같이 기다린다 (REST·STOMP가 같은 함수를 씀).
   * 재발급이 401·403이면 null (로그인 화면으로 가야 함). 네트워크 오류면 예외를 던진다.
   */
  refresh: () => Promise<string | null>
  /** 로그인이 끊겼을 때 (Access Token이 틀림·재발급 실패·정지). 로그인 기능이 토큰을 버리고 로그인 화면으로 보낸다. */
  onAuthLost: (reason: AuthLostReason, message?: string) => void
}

/** LOGIN_REQUIRED: 다시 로그인해야 함. ACCOUNT_SUSPENDED: 정지됨 (message에 정지 기한). */
export type AuthLostReason = 'LOGIN_REQUIRED' | 'ACCOUNT_SUSPENDED'

let hooks: AuthHooks | null = null

/** 로그인 기능이 앱이 뜰 때 한 번 부른다. */
export function configureAuth(next: AuthHooks): void {
  hooks = next
}

export function authHooks(): AuthHooks | null {
  return hooks
}
