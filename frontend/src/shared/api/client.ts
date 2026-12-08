import axios, { type InternalAxiosRequestConfig } from 'axios'
import { authHooks } from './authHooks'
import { getApiError } from './error'

/**
 * 모든 API 호출이 쓰는 Axios 인스턴스. 기능 코드에서 axios를 직접 가져오지 않는다 (ESLint가 막음).
 *
 * - baseURL은 상대 경로라서, 로컬(Vite proxy)과 배포(CloudFront)에서 코드를 바꾸지 않는다.
 * - withCredentials: Refresh 쿠키가 재발급·로그아웃 요청에 함께 가게 한다.
 * - timeout 10초는 기본값이다. AI 섬지기처럼 오래 걸리는 요청은 요청마다 늘린다 (apiClient.post(url, body, { timeout: 30_000 })).
 *
 * 로그인했으면 요청마다 Access Token을 붙이고, 응답이 401·403이면 specs/auth.md "에러와 프론트 동작"대로 처리한다:
 * - 401 ACCESS_TOKEN_EXPIRED: 재발급한 뒤 원래 요청을 한 번만 다시 보낸다. 다시 보낸 요청이 또 401이면 로그인 화면.
 *   요청을 보낸 뒤 이미 다른 곳에서 재발급해 토큰이 바뀌었으면(같은 만료에 늦게 온 401) 재발급하지 않고 지금 토큰으로 다시 보낸다.
 * - 그 밖의 401(ACCESS_TOKEN_INVALID 등): 재발급하지 않고 로그인 화면.
 * - 403 ACCOUNT_SUSPENDED: 재발급하지 않고 정지 안내와 함께 로그인 화면.
 * 가입·로그인·재발급·로그아웃(/auth/...)은 화면이 직접 에러를 다루므로 여기서 건드리지 않는다.
 */
export const apiClient = axios.create({
  baseURL: '/api',
  withCredentials: true,
  timeout: 10_000,
})

/** 이 클라이언트가 붙인 토큰(sessionToken)으로 보낸 요청인지, 이미 재발급 뒤 다시 보낸 요청인지. */
type SessionRequest = InternalAxiosRequestConfig & { sessionToken?: string; retried?: boolean }

function isAuthEndpoint(url: string | undefined): boolean {
  return url !== undefined && url.startsWith('/auth/')
}

apiClient.interceptors.request.use((config: SessionRequest) => {
  const token = authHooks()?.getAccessToken()
  // 개발 화면이 토큰을 손으로 넣은 요청(Authorization이 이미 있음)은 그대로 둔다.
  if (token && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${token}`
    config.sessionToken = token
  }
  return config
})

apiClient.interceptors.response.use(undefined, async (error: unknown) => {
  const hooks = authHooks()
  const config = axios.isAxiosError(error)
    ? (error.config as SessionRequest | undefined)
    : undefined
  const status = axios.isAxiosError(error) ? error.response?.status : undefined
  if (
    !hooks ||
    !config?.sessionToken ||
    isAuthEndpoint(config.url) ||
    (status !== 401 && status !== 403)
  ) {
    return Promise.reject(error)
  }
  const code = getApiError(error)?.code

  if (status === 403) {
    if (code === 'ACCOUNT_SUSPENDED') {
      hooks.onAuthLost('ACCOUNT_SUSPENDED', getApiError(error)?.message)
    }
    return Promise.reject(error)
  }

  if (code === 'ACCESS_TOKEN_EXPIRED' && !config.retried) {
    const current = hooks.getAccessToken()
    let token: string | null = current !== config.sessionToken ? current : null
    try {
      token ??= await hooks.refresh()
    } catch {
      // 네트워크 오류: 로그인은 그대로 두고 원래 요청만 실패시킨다.
      return Promise.reject(error)
    }
    if (token) {
      config.retried = true
      config.headers.Authorization = `Bearer ${token}`
      return apiClient(config)
    }
  }
  hooks.onAuthLost('LOGIN_REQUIRED')
  return Promise.reject(error)
})
