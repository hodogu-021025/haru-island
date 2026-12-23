import { useMutation, useQuery, useQueryClient, type MutationKey } from '@tanstack/react-query'
import {
  acceptInvite,
  acceptInviteLink,
  applyIslandTheme,
  blockInvite,
  cancelInvite,
  createInviteLink,
  declineInvite,
  fetchInviteLink,
  fetchIsland,
  fetchMyIslands,
  fetchReceivedInvites,
  fetchSentInvites,
  kickMember,
  leaveIsland,
  revokeInviteLink,
  sendInvite,
} from './api'

/**
 * 섬 쿼리 키. 소속이 바뀌는 일(수락·나가기·내보내기)이 생기면 islandKeys.all로 섬 관련 화면을 모두 다시 불러온다.
 * 실시간 알림(초대 도착 ISLAND_INVITE)을 받으면 islandKeys.received()를 다시 불러온다.
 */
export const islandKeys = {
  all: ['islands'] as const,
  mine: () => ['islands', 'me'] as const,
  detail: (islandId: number) => ['islands', 'detail', islandId] as const,
  sent: (islandId: number) => ['islands', 'sent', islandId] as const,
  received: () => ['islands', 'received'] as const,
  link: (token: string) => ['islands', 'link', token] as const,
  /** 나가기 요청의 키. 섬 화면이 스스로 나간 것과 내보내진 것을 구별한다. */
  leave: ['islands', 'leave'] as const,
  /** 테마 적용 요청의 키. 내가 바꾼 테마의 알림(THEME)을 받았을 때 섬 목록을 또 불러오지 않는 데 쓴다. */
  applyTheme: ['islands', 'applyTheme'] as const,
}

export function useMyIslands() {
  return useQuery({ queryKey: islandKeys.mine(), queryFn: fetchMyIslands })
}

export function useIsland(islandId: number | null) {
  return useQuery({
    queryKey: islandKeys.detail(islandId ?? 0),
    queryFn: () => fetchIsland(islandId ?? 0),
    enabled: islandId !== null,
  })
}

/** 보낸 초대와 링크 유무. 섬장만 부를 수 있어서 enabled로 막는다. */
export function useSentInvites(islandId: number, enabled: boolean) {
  return useQuery({
    queryKey: islandKeys.sent(islandId),
    queryFn: () => fetchSentInvites(islandId),
    enabled,
  })
}

export function useReceivedInvites() {
  return useQuery({ queryKey: islandKeys.received(), queryFn: fetchReceivedInvites })
}

/** 링크 정보. 410(만료·폐기)은 다시 불러도 같으므로 재시도하지 않는다. */
export function useInviteLink(token: string) {
  return useQuery({
    queryKey: islandKeys.link(token),
    queryFn: () => fetchInviteLink(token),
    retry: false,
  })
}

/** 소속·초대를 바꾸는 요청. 성공하든 실패하든 섬 화면을 서버에 맞춘다 (그 사이 다른 사람이 바꿨을 수 있음). */
function useIslandMutation<TVariables, TResult>(
  mutationFn: (variables: TVariables) => Promise<TResult>,
  mutationKey?: MutationKey,
) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationKey,
    mutationFn,
    onSettled: () => queryClient.invalidateQueries({ queryKey: islandKeys.all }),
  })
}

export const useLeaveIsland = () => useIslandMutation(leaveIsland, islandKeys.leave)
export const useKickMember = () =>
  useIslandMutation(({ islandId, userId }: { islandId: number; userId: number }) =>
    kickMember(islandId, userId),
  )
export const useSendInvite = () =>
  useIslandMutation(({ islandId, nickname }: { islandId: number; nickname: string }) =>
    sendInvite(islandId, nickname),
  )
export const useCancelInvite = () =>
  useIslandMutation(({ islandId, inviteId }: { islandId: number; inviteId: number }) =>
    cancelInvite(islandId, inviteId),
  )
export const useAcceptInvite = () => useIslandMutation(acceptInvite)
export const useDeclineInvite = () => useIslandMutation(declineInvite)
export const useBlockInvite = () => useIslandMutation(blockInvite)
export const useCreateInviteLink = () => useIslandMutation(createInviteLink)
export const useRevokeInviteLink = () => useIslandMutation(revokeInviteLink)
export const useAcceptInviteLink = () => useIslandMutation(acceptInviteLink)
/** 섬 테마 적용. 끝나면 섬 목록(theme)과 섬 정보(themeItemId)를 다시 불러온다. */
export const useApplyIslandTheme = () =>
  useIslandMutation(
    ({ islandId, itemId }: { islandId: number; itemId: number | null }) =>
      applyIslandTheme(islandId, itemId),
    islandKeys.applyTheme,
  )
