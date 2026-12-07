import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { apiClient } from '@/shared/api'

/*
 * 관리자 AI 사용량 화면의 API (specs/ai.md#ai-usage, 서버는 ai 기능의 AdminAiUsageController).
 * 관리자 공통 api.ts·queries.ts와 따로 둔 것은 이 화면에서만 쓰기 때문이다.
 */

/** AI 호출 결과 (서버의 AiCallResult와 같다). */
export type AiCallResult =
  'SUCCESS' | 'PARSE_FAILED' | 'RATE_LIMITED' | 'QUOTA_EXCEEDED' | 'PROVIDER_ERROR' | 'TIMEOUT'

export type AiCallKind = 'DRAFT' | 'QUERY'

export type AiUsageDay = {
  /** 한국 날짜 'YYYY-MM-DD' */
  date: string
  /** AI 창에서 요청한 횟수 (막힌 호출 포함) */
  calls: number
  /** Gemini에 보낸 요청 수 */
  providerRequests: number
  successes: number
  failures: number
}

export type AiUsage = {
  dailyLimit: number
  todayProviderRequests: number
  /** todayProviderRequests ÷ dailyLimit × 100, 소수 첫째 자리까지 */
  todayUsagePercent: number
  /** 오래된 날부터 오늘까지. 호출이 없는 날도 0으로 들어 있다 */
  days: AiUsageDay[]
  /** 기간 전체의 결과별 호출 수. 0이어도 모든 결과가 들어 있다 */
  results: { result: AiCallResult; count: number }[]
}

export type AiFailure = {
  id: number
  /** UTC ISO 시각 */
  createdAt: string
  userId: number
  islandId: number
  kind: AiCallKind
  result: AiCallResult
  /** 제공자 HTTP 상태 (없을 수 있음) */
  failureStatus: number | null
  failureType: string | null
  failureMessage: string | null
  durationMs: number
}

export type AiFailurePage = { items: AiFailure[]; hasMore: boolean }

export const FAILURE_PAGE_SIZE = 20

export async function fetchAiUsage(days: number): Promise<AiUsage> {
  const { data } = await apiClient.get<AiUsage>('/admin/ai-usage', { params: { days } })
  return data
}

export async function fetchAiFailures(before?: number): Promise<AiFailurePage> {
  const { data } = await apiClient.get<AiFailurePage>('/admin/ai-usage/failures', {
    params: { before, size: FAILURE_PAGE_SIZE },
  })
  return data
}

const aiUsageKeys = {
  usage: (days: number) => ['admin', 'ai-usage', days] as const,
  failures: ['admin', 'ai-usage', 'failures'] as const,
}

export function useAiUsage(days: number) {
  return useQuery({ queryKey: aiUsageKeys.usage(days), queryFn: () => fetchAiUsage(days) })
}

/** 실패 기록. [더 보기]를 누르면 마지막 id 앞의 기록을 이어서 불러온다. */
export function useAiFailures() {
  return useInfiniteQuery({
    queryKey: aiUsageKeys.failures,
    queryFn: ({ pageParam }) => fetchAiFailures(pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (lastPage) =>
      lastPage.hasMore ? lastPage.items[lastPage.items.length - 1]?.id : undefined,
  })
}
