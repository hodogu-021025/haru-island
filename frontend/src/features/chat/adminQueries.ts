import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  blindChatMessage,
  createBannedWord,
  deleteBannedWord,
  fetchAdminReports,
  fetchBannedWords,
  resolveReport,
  type ReportResolveRequest,
  type ReportStatus,
} from './adminApi'

/** 관리자 화면(신고·채팅 관리)의 쿼리 키. */
export const adminChatKeys = {
  reports: ['chat', 'admin', 'reports'] as const,
  reportList: (status: ReportStatus | undefined) => ['chat', 'admin', 'reports', status] as const,
  bannedWords: ['chat', 'admin', 'banned-words'] as const,
}

/** 신고 목록. [더 보기]를 누르면 마지막 id 앞의 신고를 이어서 불러온다 (관리자 문의 목록과 같은 방식). */
export function useAdminReports(status: ReportStatus | undefined) {
  return useInfiniteQuery({
    queryKey: adminChatKeys.reportList(status),
    queryFn: ({ pageParam }) => fetchAdminReports(status, pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (lastPage) =>
      lastPage.hasMore ? lastPage.items[lastPage.items.length - 1]?.id : undefined,
  })
}

/**
 * 신고 처리. 성공하든 실패하든 목록을 다시 불러온다.
 * 실패 중에는 "다른 관리자가 먼저 처리함"(409)이 있어서, 그때도 지금 상태를 보여 줘야 한다 (specs/errors.md CONFLICT).
 */
export function useResolveReport() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ id, request }: { id: number; request: ReportResolveRequest }) =>
      resolveReport(id, request),
    onSettled: () => queryClient.invalidateQueries({ queryKey: adminChatKeys.reports }),
  })
}

/** 금칙어 전부 (단어 순). */
export function useBannedWords() {
  return useQuery({ queryKey: adminChatKeys.bannedWords, queryFn: fetchBannedWords })
}

/**
 * 금칙어 등록. 성공하든 실패하든 목록을 다시 불러온다.
 * "이미 있는 말"(409)로 실패했으면 다른 관리자가 먼저 넣은 것이라, 그 말이 목록에 보여야 한다.
 */
export function useCreateBannedWord() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: createBannedWord,
    onSettled: () => queryClient.invalidateQueries({ queryKey: adminChatKeys.bannedWords }),
  })
}

/** 금칙어 삭제. 성공하든 실패하든 목록을 다시 불러온다 (이미 지워진 것이면 목록에서 빠져야 한다). */
export function useDeleteBannedWord() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: deleteBannedWord,
    onSettled: () => queryClient.invalidateQueries({ queryKey: adminChatKeys.bannedWords }),
  })
}

/**
 * 메시지 가리기. 다시 불러올 캐시가 없다: 채팅을 보고 있는 화면은 서버가 섬 채널로 보내는 BLINDED를 받아
 * 스스로 고친다 (useChatLive).
 */
export function useBlindChatMessage() {
  return useMutation({ mutationFn: blindChatMessage })
}
