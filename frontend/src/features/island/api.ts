import { apiClient } from '@/shared/api'

/** 섬에서의 내 역할. 내 섬이면 OWNER, 초대받아 들어간 섬이면 MEMBER. */
export type IslandRole = 'OWNER' | 'MEMBER'

/**
 * 내가 속한 섬 하나 (specs/island.md "GET /api/islands/me 응답").
 * theme은 적용한 섬 테마의 이름(상점 테마 코드, 예: 'sunset')이고 null이면 기본 테마.
 */
export type MyIsland = {
  islandId: number
  name: string
  role: IslandRole
  theme: string | null
}

export type IslandMember = {
  userId: number
  /** 탈퇴했으면 "탈퇴한 사용자" */
  nickname: string
  role: IslandRole
}

/** 섬 정보와 멤버. 멤버는 섬장이 먼저, 그다음 들어온 순서. themeItemId가 null이면 기본 테마. */
export type IslandDetail = {
  islandId: number
  name: string
  themeItemId: number | null
  members: IslandMember[]
}

/** 섬이 보낸 대기 중 초대. expiresAt은 ISO 시각 (보낸 때부터 7일). */
export type SentInvite = {
  inviteId: number
  userId: number
  nickname: string
  expiresAt: string
}

/** 지금 유효한 초대 링크가 있다는 표시. 토큰은 만들 때만 볼 수 있어서 여기에는 없다. */
export type InviteLinkSummary = {
  createdAt: string
  expiresAt: string
}

export type SentInvites = {
  items: SentInvite[]
  inviteLink: InviteLinkSummary | null
}

export type ReceivedInvite = {
  inviteId: number
  islandId: number
  islandName: string
  inviterNickname: string
  /** 지금 섬 인원 (최대 6명) */
  memberCount: number
  expiresAt: string
}

/** 새로 만든 초대 링크. token은 이 응답에서만 볼 수 있다. */
export type CreatedInviteLink = {
  token: string
  expiresAt: string
}

/** 초대 링크를 연 사람에게 보여 줄 섬 정보. */
export type InviteLinkInfo = {
  islandId: number
  islandName: string
  ownerNickname: string
  memberCount: number
  expiresAt: string
}

/** 섬 인원 상한 (specs/island.md "규칙"). */
export const MAX_MEMBERS = 6

export async function fetchMyIslands(): Promise<MyIsland[]> {
  const { data } = await apiClient.get<{ items: MyIsland[] }>('/islands/me')
  return data.items
}

export async function fetchIsland(islandId: number): Promise<IslandDetail> {
  const { data } = await apiClient.get<IslandDetail>(`/islands/${islandId}`)
  return data
}

/**
 * 섬 테마 적용 (섬장만, 상점에서 산 테마만). itemId가 null이면 기본 테마로 되돌린다.
 * 섬장이 아니면 403 NOT_ISLAND_OWNER, 갖지 않은 테마면 404 NOT_FOUND. 바뀌면 서버가 그 섬에 THEME을 보내 접속한 사람 화면이 바로 바뀐다.
 */
export async function applyIslandTheme(islandId: number, itemId: number | null): Promise<void> {
  await apiClient.put(`/islands/${islandId}/theme`, { itemId })
}

export async function leaveIsland(islandId: number): Promise<void> {
  await apiClient.delete(`/islands/${islandId}/members/me`)
}

export async function kickMember(islandId: number, userId: number): Promise<void> {
  await apiClient.delete(`/islands/${islandId}/members/${userId}`)
}

export async function fetchSentInvites(islandId: number): Promise<SentInvites> {
  const { data } = await apiClient.get<SentInvites>(`/islands/${islandId}/invites`)
  return data
}

/** 닉네임으로 초대. 같은 사람에게 이미 유효한 초대가 있으면 그 초대를 그대로 돌려준다. */
export async function sendInvite(islandId: number, nickname: string): Promise<SentInvite> {
  const { data } = await apiClient.post<SentInvite>(`/islands/${islandId}/invites`, { nickname })
  return data
}

export async function cancelInvite(islandId: number, inviteId: number): Promise<void> {
  await apiClient.delete(`/islands/${islandId}/invites/${inviteId}`)
}

export async function fetchReceivedInvites(): Promise<ReceivedInvite[]> {
  const { data } = await apiClient.get<{ items: ReceivedInvite[] }>('/invites')
  return data.items
}

/** 초대 수락. 들어간 섬을 돌려준다. */
export async function acceptInvite(inviteId: number): Promise<MyIsland> {
  const { data } = await apiClient.post<MyIsland>(`/invites/${inviteId}/accept`)
  return data
}

export async function declineInvite(inviteId: number): Promise<void> {
  await apiClient.post(`/invites/${inviteId}/decline`)
}

/** 초대를 거절하고 그 섬의 초대를 24시간 받지 않는다 (specs/island.md 초대 차단). */
export async function blockInvite(inviteId: number): Promise<void> {
  await apiClient.post(`/invites/${inviteId}/block`)
}

/** 링크를 새로 만든다. 이전 링크는 바로 무효가 된다. */
export async function createInviteLink(islandId: number): Promise<CreatedInviteLink> {
  const { data } = await apiClient.post<CreatedInviteLink>(`/islands/${islandId}/invite-link`)
  return data
}

export async function revokeInviteLink(islandId: number): Promise<void> {
  await apiClient.delete(`/islands/${islandId}/invite-link`)
}

export async function fetchInviteLink(token: string): Promise<InviteLinkInfo> {
  const { data } = await apiClient.get<InviteLinkInfo>(`/invite-links/${encodeURIComponent(token)}`)
  return data
}

export async function acceptInviteLink(token: string): Promise<MyIsland> {
  const { data } = await apiClient.post<MyIsland>(
    `/invite-links/${encodeURIComponent(token)}/accept`,
  )
  return data
}

/** 메신저로 보낼 초대 링크 주소. 배포·로컬 모두 지금 주소를 기준으로 만든다. */
export function inviteLinkUrl(token: string): string {
  return `${window.location.origin}/invite/${token}`
}
