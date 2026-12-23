import { create } from 'zustand'
import { configureAuth, getApiError, getHttpStatus, queryClient } from '@/shared/api'
import { stopStomp, type AccessToken, type StompAuth } from '@/shared/ws'
import {
  login as loginApi,
  logout as logoutApi,
  oauthSignup,
  refreshToken,
  withdraw as withdrawApi,
  type TokenGrant,
} from './api'

/*
 * 로그인 상태와 Access Token (specs/auth.md "토큰").
 *
 * - Access Token은 메모리(이 저장소)에만 둔다. localStorage·sessionStorage·쿠키에 넣지 않는다 (XSS로 훔쳐 가지 못하게).
 * - Refresh Token은 HttpOnly 쿠키라 JS가 만지지 않는다. 재발급·로그아웃 요청에 브라우저가 알아서 싣는다.
 * - 새로고침하면 메모리가 비므로, 앱이 뜰 때 재발급을 한 번 불러 로그인 상태를 되살린다 (startAuth).
 * - 만료 90초 전에 미리 재발급한다 (명세: 1~2분 전). 만료는 서버 시계 값이라 이 브라우저 시계로 옮겨서 잰다 (api.ts TokenGrant).
 * - 재발급은 한 번에 하나만 보낸다. REST의 401 처리, 미리 재발급, STOMP 재연결이 모두 같은 refresh를 쓴다. Refresh Token은 쓸 때마다
 *   바뀌어서, 따로 거의 동시에 보내면 늦은 쪽이 서버의 10초 유예에 기대게 된다.
 * - 재발급 응답을 받지 못하면(끊김·시간 초과) 서버가 이미 토큰을 바꿨을 수 있다. 10초 유예가 지나 옛 쿠키로 다시 보내면 재사용으로 몰려
 *   강제 로그아웃되므로, 유예 안에 바로 다시 보낸다.
 *
 * 토큰은 서버 데이터가 아니라 이 브라우저의 로그인 상태라서 Zustand에 둔다 (CONVENTIONS 13은 서버 데이터를 복사하지 말라는 규칙).
 */

/** unknown: 앱이 막 떠서 재발급으로 확인하는 중. */
export type AuthStatus = 'unknown' | 'authenticated' | 'anonymous'

/** 로그인 화면에 보여 줄 "왜 로그인 화면으로 왔는지". 처음 들어온 사람에게는 없다. */
type AuthNotice = {
  kind: 'expired' | 'suspended' | 'reused' | 'other-device' | 'withdrawn'
  message: string
}

type SessionState = {
  status: AuthStatus
  token: AccessToken | null
  /**
   * 로그인한 회원의 번호. 로그인하지 않았으면 null. 다른 탭에서 다른 계정으로 로그인하면 로그아웃을 거치지 않고 바뀐다.
   * 회원마다 따로여야 하는 것을 탭에 들고 있으면 status가 아니라 이 값이 바뀔 때 비운다.
   */
  account: string | null
  notice: AuthNotice | null
}

export const useSession = /* @__PURE__ */ create<SessionState>()(() => ({
  status: 'unknown',
  token: null,
  account: null,
  notice: null,
}))

/** 만료 몇 ms 전에 미리 재발급할지. */
const REFRESH_BEFORE_EXPIRY_MS = 90_000
/** 미리 재발급을 이보다 빨리 하지 않는다. 시계나 응답 값이 이상해도 재발급을 쉬지 않고 반복하지 않게 한다. */
const MIN_REFRESH_DELAY_MS = 10_000
/** 탈퇴 요청을 보내기 전에 토큰이 이만큼도 남지 않았으면 먼저 재발급한다. API 시간 제한(10초)보다 길게 둔다. */
const WITHDRAW_MIN_TOKEN_LIFE_MS = 30_000
/**
 * 답을 받지 못한 탈퇴 요청이 서버에서 끝날 때까지 넉넉히 잡은 시간. 답을 잃은 직후의 재발급은 탈퇴가 커밋되기 전에 성공할 수 있어서,
 * 이만큼 지난 뒤에도 재발급이 되어야 탈퇴되지 않은 것으로 본다.
 */
const WITHDRAWAL_SETTLE_MS = 60_000
/** 미리 재발급이 네트워크 오류로 끝나면 이만큼 뒤에 다시 해 본다. 그 사이 만료되면 다음 요청의 401이 재발급을 다시 부른다. */
const REFRESH_FALLBACK_MS = 30_000
/** 재발급 응답을 받지 못했을 때 다시 보내기 전에 쉬는 시간. 서버의 10초 유예 안에 끝나게 짧게 둔다 (api.ts REFRESH_TIMEOUT_MS). */
const REFRESH_RETRY_DELAYS_MS = [1_000, 1_000]

let refreshTimer: ReturnType<typeof setTimeout> | undefined
let refreshing: Promise<string | null> | null = null
let loggingOut: Promise<void> | null = null
/** 탈퇴 요청을 보내는 중인지 (withdrawNow). */
let withdrawing = false
/** 탈퇴 요청의 답을 받지 못한 시각. 탈퇴됐는지 모르는 동안에만 있다. 이때 로그인이 끝나면 탈퇴됐을 수도 있다고 안내한다 (signOut). */
let withdrawalLostAt: number | null = null
/** 지금 토큰의 만료를 이 브라우저 시계로 옮긴 시각. 로그아웃이 실패하면 미리 재발급을 다시 걸 때 쓴다. */
let localExpiresAt = 0
/**
 * 로그인 세대. 로그인(비밀번호·구글 가입)하거나 로그아웃할 때마다 늘린다. 재발급은 시작할 때의 세대를 기억했다가, 그 사이 세대가 바뀌었으면 결과를
 * 버린다 (늦게 온 재발급 응답이 방금 한 로그인을 덮거나 로그아웃한 사람을 다시 로그인시키지 않게).
 */
let generation = 0

function scheduleRefresh(expiresAt: number): void {
  clearTimeout(refreshTimer)
  localExpiresAt = expiresAt
  const delay = Math.max(expiresAt - Date.now() - REFRESH_BEFORE_EXPIRY_MS, MIN_REFRESH_DELAY_MS)
  refreshTimer = setTimeout(() => {
    refresh().catch(() => {
      refreshTimer = setTimeout(() => void refresh().catch(() => undefined), REFRESH_FALLBACK_MS)
    })
  }, delay)
}

/** Access Token(JWT)의 회원 번호(sub). 검증하지 않고 읽기만 한다: 계정이 바뀌었는지 비교하는 데만 쓴다. */
function tokenSubject(token: string): string | null {
  try {
    const payload = (token.split('.')[1] ?? '').replace(/-/g, '+').replace(/_/g, '/')
    const sub: unknown = (JSON.parse(atob(payload)) as { sub?: unknown }).sub
    return typeof sub === 'string' ? sub : null
  } catch {
    return null
  }
}

function signIn(grant: TokenGrant): void {
  const previous = useSession.getState().account
  const account = tokenSubject(grant.accessToken)
  const token = {
    token: grant.accessToken,
    expiresAt: grant.accessTokenExpiresAt,
    localExpiresAt: grant.localExpiresAt,
  }
  if (withdrawalLostAt !== null && Date.now() - withdrawalLostAt > WITHDRAWAL_SETTLE_MS) {
    withdrawalLostAt = null
  }
  useSession.setState({ status: 'authenticated', token, account, notice: null })
  scheduleRefresh(grant.localExpiresAt)
  // 다른 탭에서 다른 계정으로 로그인하면 쿠키가 바뀌어, 이 탭의 재발급이 그 계정의 토큰을 받는다. 앞 계정의 데이터를 버리고 새로 받는다.
  if (previous !== null && previous !== account) {
    void queryClient.resetQueries()
  }
}

/** 로그인 화면에 정지 안내를 띄운다. 서버 문구에는 정지 기한이 들어 있다 (구글 가입 화면이 403을 받았을 때). */
export function showSuspendedNotice(message: string): void {
  useSession.setState({ notice: { kind: 'suspended', message } })
}

/** 로그인 화면의 안내(로그인이 끝난 까닭)를 지운다. */
export function clearNotice(): void {
  useSession.setState({ notice: null })
}

/**
 * 로그인이 끊겼다: 토큰과 서버 데이터 캐시를 버리고 실시간 연결도 멈춘다. 다른 사람이 같은 탭에서 로그인해도 앞 사람의 데이터가 보이지 않고
 * 앞 사람의 연결로 보내고 받지 않게 한다 (연결은 start가 이미 시작했으면 다시 시작하지 않으므로, 여기서 멈춰야 다음 로그인이 새로 연결한다).
 */
function signOut(notice: AuthNotice | null): void {
  generation++
  clearTimeout(refreshTimer)
  stopStomp()
  // 탈퇴의 답을 모르는 동안 로그인이 끝났다. 탈퇴돼서인지 다른 까닭(다른 기기에서 로그인 등)인지 401로는 구별할 수 없어 둘 다 맞는 말로 안내한다.
  const mayBeWithdrawn = withdrawing || withdrawalLostAt !== null
  withdrawalLostAt = null
  useSession.setState({
    status: 'anonymous',
    token: null,
    account: null,
    notice:
      mayBeWithdrawn && notice?.kind === 'expired'
        ? {
            kind: 'expired',
            message: '로그인이 끝났어요. 탈퇴가 처리됐다면 이 계정으로 다시 로그인할 수 없어요.',
          }
        : notice,
  })
  queryClient.clear()
}

/**
 * 다른 기기에서 로그인해 실시간 연결이 끊겼다 (close 4004, specs/world.md). 그 기기의 로그인으로 이 기기의 Refresh Token은 이미
 * 무효라서 서버에 로그아웃을 보내지 않고 이 브라우저에서만 끝낸다. 재발급에 맡기면 "로그인이 끝났어요"로만 안내되어 따로 둔다.
 */
export function signOutByOtherDevice(): void {
  if (useSession.getState().status !== 'authenticated') return
  signOut({
    kind: 'other-device',
    message: '다른 기기에서 로그인되었어요. 이 기기에서 쓰려면 다시 로그인해 주세요.',
  })
}

/** 응답을 받지 못한 실패인지 (끊김·시간 초과·5xx). 서버가 토큰을 바꿨는지 알 수 없으니 유예 안에 다시 보내 확인한다. */
function isLostResponse(error: unknown): boolean {
  const status = getHttpStatus(error)
  return status === undefined || status >= 500
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

/**
 * 재발급 요청. 응답을 받지 못하면 서버의 10초 유예 안에 바로 다시 보낸다. 유예 안에 직전 토큰으로 온 요청은 지금 유효한 토큰으로 쿠키를
 * 다시 받으므로, 앞 요청이 서버에서 토큰을 바꿨어도 브라우저가 새 쿠키를 갖게 된다.
 */
async function requestRefresh(stillWanted: () => boolean): Promise<TokenGrant> {
  for (let attempt = 0; ; attempt++) {
    try {
      return await refreshToken()
    } catch (error) {
      const wait = REFRESH_RETRY_DELAYS_MS[attempt]
      if (!isLostResponse(error) || wait === undefined) throw error
      await sleep(wait)
      if (!stillWanted()) throw error
    }
  }
}

/**
 * 재발급. 진행 중이면 그 결과를 같이 기다린다.
 *
 * @returns 새 Access Token. 재발급이 401(로그인 기록 없음·재사용 감지 등)이나 403(정지)이면 로그아웃시키고 null. 이때 다시 재발급하지
 *     않는다 (errors.md "무한 루프 방지"). 재발급하는 사이 로그인·로그아웃이 따로 일어났으면 결과를 버리고 지금 토큰(없으면 null).
 * @throws 네트워크 오류(다시 보내도 응답을 받지 못함), 또는 로그아웃·탈퇴 중. 로그인 상태는 그대로 둔다
 */
export function refresh(): Promise<string | null> {
  // 로그아웃 요청과 재발급이 엇갈리면 로그아웃이 옛 쿠키를 싣게 된다. 로그아웃이 끝날 때까지 새로 보내지 않는다.
  if (loggingOut) return Promise.reject(new Error('로그아웃하는 중이에요.'))
  if (withdrawing) return Promise.reject(new Error('탈퇴하는 중이에요.'))
  refreshing ??= (async () => {
    const startedIn = generation
    const stillWanted = () => generation === startedIn
    // 결과를 버릴 때는 지금 토큰을 돌려준다. 그 사이 다시 로그인했으면 부른 쪽이 새 토큰으로 다시 보내고, 로그아웃했으면 null이다.
    const currentToken = () => useSession.getState().token?.token ?? null
    try {
      const grant = await requestRefresh(stillWanted)
      if (!stillWanted()) return currentToken()
      signIn(grant)
      return grant.accessToken
    } catch (error) {
      const status = getHttpStatus(error)
      if (status !== 401 && status !== 403) throw error
      if (!stillWanted()) return currentToken()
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
  // 앱이 뜰 때 보낸 재발급이 끝난 뒤 보낸다. 재발급의 401 응답은 쿠키를 지우므로, 로그인 응답보다 늦게 오면 새 쿠키가 지워진다.
  await refreshing?.catch(() => undefined)
  const grant = await loginApi(email, password)
  // 그 사이 다시 시작된 재발급의 결과도 이 로그인을 덮지 않게 한다.
  generation++
  signIn(grant)
}

/** 구글 가입(닉네임 입력). 가입하면 바로 로그인된다. 실패하면 예외를 그대로 던진다 (화면이 code로 안내). */
export async function signUpWithGoogle(nickname: string): Promise<void> {
  // 비밀번호 로그인과 같다: 앱 시작 재발급의 401이 새 쿠키를 지우지 않게 끝난 뒤 보내고, 늦게 온 재발급 결과가 덮지 않게 세대를 바꾼다.
  await refreshing?.catch(() => undefined)
  const grant = await oauthSignup(nickname)
  generation++
  signIn(grant)
}

/**
 * 로그아웃. 서버가 쿠키를 지웠다고 답해야 이 브라우저에서도 로그아웃한다.
 *
 * 요청이 실패하면(네트워크 오류·5xx) Refresh 쿠키가 남아 있을 수 있다. 여기서 로그아웃한 것처럼 보이면, 공용 PC에서 다음 사람이
 * 새로고침했을 때 앱 시작 재발급이 성공해 앞 사람으로 로그인된다. 그래서 로그인 상태를 그대로 두고 예외를 던진다 (화면이 다시 시도하게 안내).
 */
export function signOutNow(): Promise<void> {
  loggingOut ??= (async () => {
    clearTimeout(refreshTimer)
    try {
      // 진행 중인 재발급이 끝난 뒤 보낸다. 그 재발급이 쿠키를 바꾸므로, 먼저 보내면 로그아웃이 옛 쿠키를 실어 서버의 로그인 기록이 남는다.
      await refreshing?.catch(() => undefined)
      // 그 재발급이 401이었으면 이미 로그아웃됐다 (서버가 쿠키도 지움).
      if (useSession.getState().status !== 'authenticated') return
      await logoutApi()
      signOut(null)
    } catch (error) {
      if (useSession.getState().status === 'authenticated') scheduleRefresh(localExpiresAt)
      throw error
    } finally {
      loggingOut = null
    }
  })()
  return loggingOut
}

/** 탈퇴를 누른 계정과 지금 로그인된 계정이 다르다 (다른 탭에서 다른 계정으로 로그인함). */
export class AccountChangedError extends Error {}

/**
 * 탈퇴 (specs/auth.md "회원 탈퇴"). 되돌릴 수 없다. 성공하면 "탈퇴했어요" 안내와 함께 로그인 화면으로 간다.
 * 실패하면 예외를 그대로 던지고 로그인 상태는 둔다 (화면이 code로 안내).
 *
 * 서버는 탈퇴를 저장하자마자 실시간 연결을 끊는다(4005). 그 신호가 이 요청의 응답보다 먼저 오면 재발급이 401을 받아 "로그인이 끝났어요"로
 * 안내하게 되므로, 요청을 보내는 동안에는 재발급을 막는다. 그래서 만료가 가까우면 막기 전에 미리 재발급해 둔다.
 *
 * @throws AccountChangedError 그 재발급이 다른 계정의 토큰을 받아 왔다. 사라지는 것을 보여 준 계정이 아니므로 보내지 않는다
 */
export async function withdrawNow(password: string): Promise<void> {
  if (withdrawing) return
  const asked = useSession.getState().account
  await refreshing?.catch(() => undefined)
  if (localExpiresAt - Date.now() < WITHDRAW_MIN_TOKEN_LIFE_MS) await refresh()
  // 그 재발급이 401이었으면 이미 로그아웃됐고, 로그인 화면이 까닭을 안내한다.
  if (useSession.getState().status !== 'authenticated') return
  if (useSession.getState().account !== asked) throw new AccountChangedError()
  withdrawing = true
  try {
    await withdrawApi(password)
    signOut({ kind: 'withdrawn', message: '탈퇴했어요. 그동안 하루섬을 찾아 주셔서 고마워요.' })
  } catch (error) {
    const lost = isLostResponse(error)
    withdrawalLostAt = lost && useSession.getState().status === 'authenticated' ? Date.now() : null
    // 답만 잃었으면 이미 탈퇴됐을 수 있다. 재발급으로 확인한다: 탈퇴됐으면 401이라 로그인 화면으로 가고(signOut), 아니면 그대로 다시 누를 수
    // 있다. 탈퇴 중에는 재발급을 막아 두었으므로 먼저 푼다. 그사이 다른 요청의 401로 이미 로그아웃됐으면 그때 한 안내를 그대로 둔다.
    withdrawing = false
    if (withdrawalLostAt !== null) await refresh().catch(() => undefined)
    throw error
  } finally {
    withdrawing = false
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
