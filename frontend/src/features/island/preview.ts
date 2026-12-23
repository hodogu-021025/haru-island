import type { QueryClient } from '@tanstack/react-query'
import { meKeys, type Me } from '@/features/auth'
import type { InviteLinkInfo, IslandDetail, MyIsland, ReceivedInvite, SentInvites } from './api'
import { islandKeys } from './queries'

/**
 * 개발 화면의 "예시로 보기"에서 쓰는 가짜 데이터. 로그인 없이 화면 모양을 볼 때만 쓴다.
 * 버튼을 누르면 서버로 요청이 나가므로 401이 날 수 있다.
 */
export const PREVIEW_LINK_TOKEN = 'preview'

const DAY = 24 * 60 * 60 * 1000
const inDays = (days: number) => new Date(Date.now() + days * DAY).toISOString()

const ME: Me = {
  id: 1,
  email: null,
  nickname: '하루',
  role: 'USER',
  hasPassword: true,
  googleConnected: false,
  avatar: { character: 'character-female-a', pet: null },
}

const MY_ISLANDS: MyIsland[] = [{ islandId: 1, name: '하루의 섬', role: 'OWNER', theme: null }]

const DETAIL: IslandDetail = {
  islandId: 1,
  name: '하루의 섬',
  themeItemId: null,
  members: [
    { userId: 1, nickname: '하루', role: 'OWNER' },
    { userId: 2, nickname: '바다', role: 'MEMBER' },
    { userId: 3, nickname: '노을', role: 'MEMBER' },
  ],
}

const SENT: SentInvites = {
  items: [{ inviteId: 11, userId: 4, nickname: '파도', expiresAt: inDays(6) }],
  inviteLink: { createdAt: new Date().toISOString(), expiresAt: inDays(7) },
}

const RECEIVED: ReceivedInvite[] = [
  {
    inviteId: 21,
    islandId: 7,
    islandName: '별빛의 섬',
    inviterNickname: '별빛',
    memberCount: 2,
    expiresAt: inDays(5),
  },
]

const LINK: InviteLinkInfo = {
  islandId: 1,
  islandName: '하루의 섬',
  ownerNickname: '하루',
  memberCount: 3,
  expiresAt: inDays(7),
}

/** 예시 데이터를 넣고, 다시 불러오지 않게 막는다. 돌려준 함수를 부르면 원래대로 돌린다. */
export function startPreview(queryClient: QueryClient): () => void {
  queryClient.setQueryDefaults(islandKeys.all, { staleTime: Infinity, retry: false })
  queryClient.setQueryDefaults(meKeys.me, { staleTime: Infinity, retry: false })
  queryClient.setQueryData(meKeys.me, ME)
  queryClient.setQueryData(islandKeys.mine(), MY_ISLANDS)
  queryClient.setQueryData(islandKeys.detail(1), DETAIL)
  queryClient.setQueryData(islandKeys.sent(1), SENT)
  queryClient.setQueryData(islandKeys.received(), RECEIVED)
  queryClient.setQueryData(islandKeys.link(PREVIEW_LINK_TOKEN), LINK)
  return () => {
    queryClient.setQueryDefaults(islandKeys.all, {})
    queryClient.removeQueries({ queryKey: islandKeys.all })
    queryClient.setQueryDefaults(meKeys.me, {})
    queryClient.removeQueries({ queryKey: meKeys.me })
  }
}
