import { create } from 'zustand'
import { configureAuth, getApiError, getHttpStatus, queryClient } from '@/shared/api'
import type { AccessToken, StompAuth } from '@/shared/ws'
import {
  login as loginApi,
  logout as logoutApi,
  oauthSignup,
  refreshToken,
  type TokenResponse,
} from './api'

/*
 * 로그인 상태와 Access Token (specs/auth.md "토큰").
 *
 * - Access Token은 메모리(이 저장소)에만 둔다. localStorage·sessionStorage·쿠키에 넣지 않는다 (XSS로 훔쳐 가지 못하게).
 * - Refresh Token은 HttpOnly 쿠키라 JS가 만지지 않는다. 재발급·로그아웃 요청에 브라우저가 알아서 싣는다.
 * - 새로고침하면 메모리가 비므로, 앱이 뜰 때 재발급을 한 번 불러 로그인 상태를 되살린다 (startAuth).
 * - 만료 90초 전에 미리 재발급한다 (명세: 1~2분 전).
 * - 재발급은 한 번에 하나만 보낸다. REST의 401 처리, 미리 재발급, STOMP 재연결이 모두 같은 refresh를 쓴다. Refresh Token은 쓸 때마다
 *   바뀌어서, 따로 거의 동시에 보내면 늦은 쪽이 서버의 10초 유예에 기대게 된다.
 *
 * 토큰은 서버 데이터가 아니라 이 브라우저의 로그인 상태라서 Zustand에 둔다 (CONVENTIONS 13은 서버 데이터를 복사하지 말라는 규칙).
 */

/** unknown: 앱이 막 떠서 재발급으로 확인하는 중. */
export type AuthStatus = 'unknown' | 'authenticated' | 'anonymous'

/** 로그인 화면에 보여 줄 "왜 로그인 화면으로 왔는지". 처음 들어온 사람에게는 없다. */
export type AuthNotice = { kind: 'expired' | 'suspended' | 'reused'; message: string }

type SessionState = {
  status: AuthStatus
  token: AccessToken | null
  notice: AuthNotice | null
}

export const useSession = /* @__PURE__ */ create<SessionState>()(() => ({
  status: 'unknown',
  token: null,
  notice: null,
}))

/** 만료 몇 ms 전에 미리 재발급할지. */
const REFRESH_BEFORE_EXPIRY_MS = 90_000

let refreshTimer: ReturnType<typeof setTimeout> | undefined
let refreshing: Promise<string | null> | null = null

function scheduleRefresh(expiresAt: string): void {
  clearTimeout(refreshTimer)
  const delay = Math.max(new Date(expiresAt).getTime() - Date.now() - REFRESH_BEFORE_EXPIRY_MS, 0)
  // 네트워크 오류로 실패하면 30초 뒤 다시 해 본다. 그 사이 만료되면 다음 요청의 401이 재발급을 다시 부른다.
  refreshTimer = setTimeout(() => {
    refresh().catch(() => {
      refreshTimer = setTimeout(() => void refresh().catch(() => undefined), 30_000)
    })
  }, delay)
}

function signIn(response: TokenResponse): void {
  const token = { token: response.accessToken, expiresAt: response.accessTokenExpiresAt }
  useSession.setState({ status: 'authenticated', token, notice: null })
  scheduleRefresh(token.expiresAt)
}

/** 로그인 화면에 정지 안내를 띄운다. 서버 문구에는 정지 기한이 들어 있다 (구글 가입 화면이 403을 받았을 때). */
export function showSuspendedNotice(message: string): void {
  useSession.setState({ notice: { kind: 'suspended', message } })
}

/** 로그인 화면의 안내(로그인이 끝난 까닭)를 지운다. */
export function clearNotice(): void {
  useSession.setState({ notice: null })
}

/** 로그인이 끊겼다: 토큰과 서버 데이터 캐시를 버린다. 다른 사람이 같은 탭에서 로그인해도 앞 사람의 데이터가 보이지 않게 한다. */
function signOut(notice: AuthNotice | null): void {
  clearTimeout(refreshTimer)
  useSession.setState({ status: 'anonymous', token: null, notice })
  queryClient.clear()
}

/**
 * 재발급. 진행 중이면 그 결과를 같이 기다린다.
 *
 * @returns 새 Access Token. 재발급이 401(로그인 기록 없음·재사용 감지 등)이나 403(정지)이면 로그아웃시키고 null. 이때 다시 재발급하지
 *     않는다 (errors.md "무한 루프 방지").
 * @throws 네트워크 오류. 로그인 상태는 그대로 둔다
 */
export function refresh(): Promise<string | null> {
  refreshing ??= (async () => {
    try {
      const response = await refreshToken()
      signIn(response)
      return response.accessToken
    } catch (error) {
      const status = getHttpStatus(error)
      if (status !== 401 && status !== 403) throw error
      const apiError = getApiError(error)
      // 앱이 처음 뜰 때 로그인 기록이 없는 것은 안내할 일이 아니다 (처음 온 사람).
      const wasSignedIn = useSession.getState().status === 'authenticated'
      signOut(
        apiError?.code === 'REFRESH_TOKEN_REUSED'
          ? { kind: 'reused', message: apiError.message }
          : apiError?.code === 'ACCOUNT_SUSPENDED'
            ? { kind: 'suspended', message: apiError.message }
            : wasSignedIn
              ? { kind: 'expired', message: '로그인이 끝났어요. 다시 로그인해 주세요.' }
              : null,
      )
      return null
    } finally {
      refreshing = null
    }
  })()
  return refreshing
}

/** 이메일·비밀번호 로그인. 실패하면 예외를 그대로 던진다 (화면이 code로 안내). */
export async function signInWithPassword(email: string, password: string): Promise<void> {
  signIn(await loginApi(email, password))
}

/** 구글 가입(닉네임 입력). 가입하면 바로 로그인된다. 실패하면 예외를 그대로 던진다 (화면이 code로 안내). */
export async function signUpWithGoogle(nickname: string): Promise<void> {
  signIn(await oauthSignup(nickname))
}

/** 로그아웃. 서버는 항상 200이지만, 네트워크 오류여도 이 브라우저에서는 로그아웃한다. */
export async function signOutNow(): Promise<void> {
  try {
    await logoutApi()
  } catch {
    // 서버의 로그인 기록은 14일 뒤 만료된다. 쿠키는 남지만 다음에 로그인하면 바뀐다.
  } finally {
    signOut(null)
  }
}

let started = false

/** 앱이 뜰 때 한 번: API 클라이언트에 토큰 방법을 알려 주고, 재발급으로 로그인 상태를 되살린다. */
export function startAuth(): void {
  if (started) return
  started = true
  configureAuth({
    getAccessToken: () => useSession.getState().token?.token ?? null,
    refresh,
    onAuthLost: (reason, message) => {
      if (useSession.getState().status !== 'authenticated') return
      signOut(
        reason === 'ACCOUNT_SUSPENDED'
          ? { kind: 'suspended', message: message ?? '이용이 정지된 계정입니다' }
          : { kind: 'expired', message: '로그인이 끝났어요. 다시 로그인해 주세요.' },
      )
    },
  })
  refresh().catch(() => {
    // 네트워크 오류로 확인하지 못함: 로그인 화면에서 다시 시도할 수 있게 비로그인으로 시작한다.
    if (useSession.getState().status === 'unknown') useSession.setState({ status: 'anonymous' })
  })
}

/** 실시간 연결(shared/ws)에 넘길 토큰 방법. REST와 같은 재발급을 쓴다. */
export const stompAuth: StompAuth = {
  getToken: () => useSession.getState().token,
  refresh: async () => ((await refresh()) ? useSession.getState().token : null),
}
