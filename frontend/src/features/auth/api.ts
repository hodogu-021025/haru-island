import { apiClient } from '@/shared/api'

/*
 * 내 정보 API (specs/auth.md "내 정보", "아바타 캐릭터·펫").
 * 아바타 이름은 서버가 정해진 목록으로 검사한다. 어떤 이름이 있는지는 3D 모델 목록(features/world)이 알고, 여기서는 글자로만 다룬다.
 */

/** 3D 섬의 내 아바타 캐릭터와 따라다니는 펫(없으면 null). */
export type MyAvatar = {
  character: string
  pet: string | null
}

export type Me = {
  id: number
  /** 구글로만 가입한 회원은 null */
  email: string | null
  nickname: string
  role: 'USER' | 'ADMIN'
  hasPassword: boolean
  /** 구글 계정이 연결돼 있는지 (구글로 가입했거나 설정에서 연결함) */
  googleConnected: boolean
  avatar: MyAvatar
}

export async function fetchMe(): Promise<Me> {
  const { data } = await apiClient.get<Me>('/me')
  return data
}

/** 캐릭터와 펫을 함께 덮어쓴다. 목록에 없는 이름이면 400 INVALID_INPUT (fieldErrors의 field는 character·pet). */
export async function updateMyAvatar(avatar: MyAvatar): Promise<MyAvatar> {
  const { data } = await apiClient.put<MyAvatar>('/me/avatar', avatar)
  return data
}

/** 탈퇴하면 사라지는 것 (specs/auth.md "회원 탈퇴"). */
export type WithdrawalPreview = {
  /** 함께 삭제되는 내 섬. 없으면 null */
  islandName: string | null
  /** 내 섬에서 나가게 되는 섬원 수 (나는 빼고 셈) */
  islandMemberCount: number
  balance: number
}

export async function fetchWithdrawalPreview(): Promise<WithdrawalPreview> {
  const { data } = await apiClient.get<WithdrawalPreview>('/me/withdrawal-preview')
  return data
}

/** 탈퇴한다. 되돌릴 수 없다. 비밀번호가 틀리면 400 REAUTH_FAILED. 성공하면 서버가 Refresh 쿠키를 지운다. */
export async function withdraw(password: string): Promise<void> {
  await apiClient.post('/me/withdrawal', { password })
}

/*
 * 가입·로그인·재발급·로그아웃 API (specs/auth.md). 로그인과 재발급은 Access Token을 본문으로, Refresh Token을 HttpOnly 쿠키로 준다.
 * 쿠키는 브라우저가 알아서 보관하고 보낸다 (apiClient의 withCredentials). 에러 처리는 화면과 session.ts가 한다.
 */

/** 로그인·재발급 응답. accessTokenExpiresAt은 UTC ISO 시각이다. */
type TokenResponse = {
  accessToken: string
  accessTokenExpiresAt: string
}

/**
 * 받은 토큰과, 그 만료를 이 브라우저 시계로 옮긴 시각(ms).
 *
 * accessTokenExpiresAt은 서버 시계라서, PC 시계가 틀리면 Date.now()와 바로 비교할 수 없다 (30분 넘게 빠르면 이미 만료로 보여 재발급을
 * 쉬지 않고 반복한다). 응답의 Date 헤더(서버가 응답을 만든 시각)로 남은 수명을 구해 받은 시각에 더한다. 헤더가 없으면 내 시계를 그대로 믿는다.
 */
export type TokenGrant = TokenResponse & { localExpiresAt: number }

function toGrant(data: TokenResponse, dateHeader: unknown): TokenGrant {
  const expiresAt = Date.parse(data.accessTokenExpiresAt)
  const serverNow = typeof dateHeader === 'string' ? Date.parse(dateHeader) : NaN
  const localExpiresAt = Number.isNaN(serverNow) ? expiresAt : Date.now() + (expiresAt - serverNow)
  return { ...data, localExpiresAt }
}

/**
 * 재발급 한 번의 시간 제한. 서버의 10초 유예(specs/auth.md "재발급")보다 훨씬 짧아야, 응답이 끊겼을 때 유예 안에 다시 보낼 수 있다
 * (session.ts의 refresh: 3초 + 1초 쉼 + 3초 + 1초 쉼이면 세 번째 요청도 처음 보낸 뒤 8초 안에 나간다).
 */
const REFRESH_TIMEOUT_MS = 3_000

type SignupInput = {
  email: string
  password: string
  nickname: string
}

export async function login(email: string, password: string): Promise<TokenGrant> {
  const { data, headers } = await apiClient.post<TokenResponse>('/auth/login', { email, password })
  return toGrant(data, headers.date)
}

/** 가입은 토큰을 주지 않는다. 성공하면 이어서 login을 부른다. */
export async function signup(input: SignupInput): Promise<void> {
  await apiClient.post('/auth/signup', input)
}

/** 입력하는 동안 보여 주는 안내용이다. 확인 뒤에 다른 사람이 가져갈 수 있어서 가입이 409를 줄 수도 있다. */
export async function checkNickname(nickname: string): Promise<boolean> {
  const { data } = await apiClient.get<{ available: boolean }>('/auth/check-nickname', {
    params: { nickname },
  })
  return data.available
}

/**
 * 구글 첫 로그인 뒤 닉네임을 받아 가입한다. 구글 계정은 서버가 oauth_signup 쿠키(가입 티켓)로 알아낸다.
 * 가입하면 바로 로그인돼서 로그인과 같은 응답을 준다. 티켓이 없거나 만료되면 401 OAUTH_SIGNUP_EXPIRED.
 */
export async function oauthSignup(nickname: string): Promise<TokenGrant> {
  const { data, headers } = await apiClient.post<TokenResponse>('/auth/oauth/signup', { nickname })
  return toGrant(data, headers.date)
}

export async function refreshToken(): Promise<TokenGrant> {
  const { data, headers } = await apiClient.post<TokenResponse>('/auth/refresh', undefined, {
    timeout: REFRESH_TIMEOUT_MS,
  })
  return toGrant(data, headers.date)
}

/** 항상 200이다 (토큰이 없거나 만료돼도). */
export async function logout(): Promise<void> {
  await apiClient.post('/auth/logout')
}
