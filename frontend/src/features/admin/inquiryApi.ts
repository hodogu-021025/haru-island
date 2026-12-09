import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '@/shared/api'
import { adminKeys } from './queries'

/*
 * 관리자 문의 화면의 API (specs/admin.md "문의", 서버는 AdminInquiryController).
 * 관리자 공통 api.ts·queries.ts와 따로 둔 것은 이 화면에서만 쓰기 때문이다.
 */

/** 문의 유형 (서버의 InquiryCategory와 같다). */
export type InquiryCategory = 'ACCOUNT' | 'PAYMENT' | 'BUG' | 'SUGGESTION' | 'ETC'

/** 처리 상태. OPEN은 답변이 없고, ANSWERED는 답변이 있고, CLOSED는 답변과 관계없이 끝낸 문의다. */
export type InquiryStatus = 'OPEN' | 'ANSWERED' | 'CLOSED'

export const CATEGORY_LABELS: Record<InquiryCategory, string> = {
  ACCOUNT: '계정',
  PAYMENT: '결제·재화',
  BUG: '오류 신고',
  SUGGESTION: '제안',
  ETC: '기타',
}

export const STATUS_LABELS: Record<InquiryStatus, string> = {
  OPEN: '답변 대기',
  ANSWERED: '답변 완료',
  CLOSED: '종료',
}

/** 답변 글자 수 한도 (서버의 Inquiry.CONTENT_MAX_LENGTH). */
export const ANSWER_MAX_LENGTH = 2000

/** 종료 사유 글자 수 한도 (서버의 Inquiry.CLOSE_REASON_MAX_LENGTH). 한 줄이고 비워도 된다. */
export const CLOSE_REASON_MAX_LENGTH = 200

export type AdminInquirySummary = {
  id: number
  category: InquiryCategory
  title: string
  status: InquiryStatus
  authorId: number
  /** 탈퇴했으면 "탈퇴한 사용자" */
  authorName: string
  /** UTC ISO 시각 */
  createdAt: string
  answeredAt: string | null
}

export type AdminInquiry = AdminInquirySummary & {
  content: string
  answer: string | null
  answeredById: number | null
  answeredByName: string | null
  /** 닫을 때 남긴 사유 (관리자만 봄). 닫히지 않았거나 비워 두고 닫았으면 null */
  closeReason: string | null
}

export type AdminInquiryPage = { items: AdminInquirySummary[]; hasMore: boolean }

export const INQUIRY_PAGE_SIZE = 20

/** 문의 목록, 최근 것부터. status가 없으면 전체. 다음 쪽은 받은 마지막 id를 before로 넘긴다. */
export async function fetchAdminInquiries(
  status: InquiryStatus | undefined,
  before?: number,
): Promise<AdminInquiryPage> {
  const { data } = await apiClient.get<AdminInquiryPage>('/admin/inquiries', {
    params: { status, before, size: INQUIRY_PAGE_SIZE },
  })
  return data
}

export async function fetchAdminInquiry(id: number): Promise<AdminInquiry> {
  const { data } = await apiClient.get<AdminInquiry>(`/admin/inquiries/${id}`)
  return data
}

/** 답변 (이미 답변이 있으면 409). 답하면 ANSWERED가 된다. */
export async function answerInquiry(id: number, answer: string): Promise<AdminInquiry> {
  const { data } = await apiClient.post<AdminInquiry>(`/admin/inquiries/${id}/answer`, { answer })
  return data
}

export type InquiryStatusChange = {
  status: InquiryStatus
  /** 닫을 때만 쓴다. 비웠으면 보내지 않는다 (빈 글자는 서버가 400으로 막음). */
  closeReason?: string
}

/** 종료(CLOSED) 또는 종료한 문의 다시 열기 (답변이 없으면 OPEN, 있으면 ANSWERED만 됨, 아니면 409). */
export async function changeInquiryStatus(
  id: number,
  change: InquiryStatusChange,
): Promise<AdminInquiry> {
  const { data } = await apiClient.patch<AdminInquiry>(`/admin/inquiries/${id}`, change)
  return data
}

const inquiryKeys = {
  all: ['admin', 'inquiries'] as const,
  list: (status: InquiryStatus | undefined) => ['admin', 'inquiries', 'list', status] as const,
  detail: (id: number) => ['admin', 'inquiries', 'detail', id] as const,
}

/** 문의 목록. [더 보기]를 누르면 마지막 id 앞의 문의를 이어서 불러온다. */
export function useAdminInquiries(status: InquiryStatus | undefined) {
  return useInfiniteQuery({
    queryKey: inquiryKeys.list(status),
    queryFn: ({ pageParam }) => fetchAdminInquiries(status, pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (lastPage) =>
      lastPage.hasMore ? lastPage.items[lastPage.items.length - 1]?.id : undefined,
  })
}

export function useAdminInquiry(id: number) {
  return useQuery({ queryKey: inquiryKeys.detail(id), queryFn: () => fetchAdminInquiry(id) })
}

/**
 * 답변·상태 바꾸기가 끝나면 받은 상세로 바로 바꾸고, 목록과 대시보드의 미처리 문의 수를 새로 받는다.
 * 실패해도(대개 409: 그사이 다른 관리자가 처리함) 상세를 새로 받아 지금 상태를 보여 준다.
 */
function useInquiryMutation<T>(id: number, request: (value: T) => Promise<AdminInquiry>) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: request,
    onSuccess: (inquiry) => {
      queryClient.setQueryData(inquiryKeys.detail(id), inquiry)
    },
    onError: () => {
      void queryClient.invalidateQueries({ queryKey: inquiryKeys.detail(id) })
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: [...inquiryKeys.all, 'list'] })
      void queryClient.invalidateQueries({ queryKey: adminKeys.stats })
    },
  })
}

export function useAnswerInquiry(id: number) {
  return useInquiryMutation(id, (answer: string) => answerInquiry(id, answer))
}

export function useChangeInquiryStatus(id: number) {
  return useInquiryMutation(id, (change: InquiryStatusChange) => changeInquiryStatus(id, change))
}
