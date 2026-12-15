import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import {
  fetchAdminReports,
  resolveReport,
  type ReportResolveRequest,
  type ReportStatus,
} from './adminApi'

/** 관리자 화면(신고·채팅 관리)의 쿼리 키. */
export const adminChatKeys = {
  reports: ['chat', 'admin', 'reports'] as const,
  reportList: (status: ReportStatus | undefined) => ['chat', 'admin', 'reports', status] as const,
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
