import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  disconnectAdminSession,
  fetchAdminActions,
  fetchAdminMe,
  fetchAdminMember,
  fetchAdminMembers,
  fetchAdminSessions,
  fetchAdminStats,
  suspendAdminMember,
  unsuspendAdminMember,
  type AdminActionFilter,
  type AdminMemberDetail,
  type AdminMemberFilter,
} from './api'

export const adminKeys = {
  me: ['admin', 'me'] as const,
  actions: (filter: AdminActionFilter) => ['admin', 'actions', filter] as const,
  stats: ['admin', 'stats'] as const,
  members: (filter: AdminMemberFilter) => ['admin', 'members', filter] as const,
  member: (id: number) => ['admin', 'member', id] as const,
  sessions: ['admin', 'sessions'] as const,
}

/** 관리자 화면 입장 확인. 401·403은 다시 시도해도 같으므로 재시도하지 않는다. */
export function useAdminMe(enabled: boolean) {
  return useQuery({
    queryKey: adminKeys.me,
    queryFn: fetchAdminMe,
    enabled,
    retry: false,
    staleTime: 60_000,
  })
}

/** 조치 이력. [더 보기]를 누르면 마지막 id 앞의 기록을 이어서 불러온다. */
export function useAdminActions(filter: AdminActionFilter) {
  return useInfiniteQuery({
    queryKey: adminKeys.actions(filter),
    queryFn: ({ pageParam }) => fetchAdminActions(filter, pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (lastPage) =>
      lastPage.hasMore ? lastPage.items[lastPage.items.length - 1]?.id : undefined,
  })
}

/** 대시보드 숫자. 화면을 켜 둔 동안 1분마다 새로 센다. */
export function useAdminStats() {
  return useQuery({
    queryKey: adminKeys.stats,
    queryFn: fetchAdminStats,
    refetchInterval: 60_000,
  })
}

/** 회원 목록. [더 보기]를 누르면 마지막 id 앞의 회원을 이어서 불러온다. */
export function useAdminMembers(filter: AdminMemberFilter) {
  return useInfiniteQuery({
    queryKey: adminKeys.members(filter),
    queryFn: ({ pageParam }) => fetchAdminMembers(filter, pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (lastPage) =>
      lastPage.hasMore ? lastPage.items[lastPage.items.length - 1]?.id : undefined,
  })
}

/** 회원 상세. 없는 회원(404)은 다시 시도해도 같으므로 재시도하지 않는다. */
export function useAdminMember(id: number) {
  return useQuery({
    queryKey: adminKeys.member(id),
    queryFn: () => fetchAdminMember(id),
    retry: false,
  })
}

/**
 * 정지·해제가 끝나면 받은 회원 상세로 바로 바꾸고, 상태가 보이는 회원 목록·조치 이력은 다시 받는다.
 * 대시보드 숫자는 정지와 상관없어 두지 않는다.
 */
function useMemberChanged(id: number) {
  const client = useQueryClient()
  return (member: AdminMemberDetail) => {
    client.setQueryData(adminKeys.member(id), member)
    void client.invalidateQueries({ queryKey: ['admin', 'members'] })
    void client.invalidateQueries({ queryKey: ['admin', 'actions'] })
  }
}

/** 회원 정지. days가 null이면 기한 없는 정지. */
export function useSuspendMember(id: number) {
  const onChanged = useMemberChanged(id)
  return useMutation({
    mutationFn: (input: { days: number | null; reason: string }) => suspendAdminMember(id, input),
    onSuccess: onChanged,
  })
}

/** 회원 정지 해제. */
export function useUnsuspendMember(id: number) {
  const onChanged = useMemberChanged(id)
  return useMutation({
    mutationFn: () => unsuspendAdminMember(id),
    onSuccess: onChanged,
  })
}

/** 현재 접속자 목록. 화면을 켜 둔 동안 30초마다 새로 읽는다. */
export function useAdminSessions() {
  return useQuery({
    queryKey: adminKeys.sessions,
    queryFn: fetchAdminSessions,
    refetchInterval: 30_000,
  })
}

/**
 * 강제 접속 종료. 끝나면(실패해도) 목록과 조치 이력을 다시 받는다.
 * 그사이 스스로 나가 404가 나도 목록이 바뀌었으니 다시 받아야 한다.
 */
export function useDisconnectSession() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (userId: number) => disconnectAdminSession(userId),
    onSettled: () => {
      void client.invalidateQueries({ queryKey: adminKeys.sessions })
      void client.invalidateQueries({ queryKey: ['admin', 'actions'] })
    },
  })
}
