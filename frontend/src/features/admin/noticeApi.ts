import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient, getHttpStatus } from '@/shared/api'

/*
 * 관리자 공지 화면의 API (specs/admin.md "공지사항").
 * 목록·상세는 회원과 같은 /api/notices를 쓰고, 쓰기·고치기·지우기만 /api/admin/notices다.
 */

/** 제목·내용 글자 수 한도 (서버의 Notice.TITLE_MAX_LENGTH, CONTENT_MAX_LENGTH). */
export const NOTICE_TITLE_MAX_LENGTH = 100
export const NOTICE_CONTENT_MAX_LENGTH = 5000
/** 고정할 수 있는 공지 수 (서버의 Notice.MAX_PINNED). 넘으면 409 TOO_MANY_PINNED_NOTICES */
export const MAX_PINNED_NOTICES = 3

export const NOTICE_PAGE_SIZE = 20

export type NoticeSummary = {
  id: number
  title: string
  pinned: boolean
  /** UTC ISO 시각 */
  createdAt: string
}

export type Notice = NoticeSummary & {
  content: string
  updatedAt: string
}

/** pinned는 고정 공지 전부라 첫 쪽에만 담기고, items는 고정 안 된 공지다. */
export type NoticePage = { pinned: NoticeSummary[]; items: NoticeSummary[]; hasMore: boolean }

export type NoticeInput = { title: string; content: string; pinned: boolean }

/** 공지 목록, 최근 것부터. 다음 쪽은 받은 마지막 id를 before로 넘긴다. */
export async function fetchNotices(before?: number): Promise<NoticePage> {
  const { data } = await apiClient.get<NoticePage>('/notices', {
    params: { before, size: NOTICE_PAGE_SIZE },
  })
  return data
}

export async function fetchNotice(id: number): Promise<Notice> {
  const { data } = await apiClient.get<Notice>(`/notices/${id}`)
  return data
}

export async function createNotice(input: NoticeInput): Promise<Notice> {
  const { data } = await apiClient.post<Notice>('/admin/notices', input)
  return data
}

/** 세 값을 모두 덮어쓴다. 지운 공지면 404, 고정이 이미 3개면 409. */
export async function updateNotice(id: number, input: NoticeInput): Promise<Notice> {
  const { data } = await apiClient.put<Notice>(`/admin/notices/${id}`, input)
  return data
}

/** 지운 표시만 한다 (행은 남음). 이미 지웠으면 404. */
export async function deleteNotice(id: number): Promise<void> {
  await apiClient.delete(`/admin/notices/${id}`)
}

const noticeKeys = {
  all: ['admin', 'notices'] as const,
  list: ['admin', 'notices', 'list'] as const,
  detail: (id: number) => ['admin', 'notices', 'detail', id] as const,
}

/** 공지 목록. [더 보기]를 누르면 마지막 id 앞의 공지를 이어서 불러온다. */
export function useNotices() {
  return useInfiniteQuery({
    queryKey: noticeKeys.list,
    queryFn: ({ pageParam }) => fetchNotices(pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (lastPage) =>
      lastPage.hasMore ? lastPage.items[lastPage.items.length - 1]?.id : undefined,
  })
}

export function useNotice(id: number) {
  return useQuery({ queryKey: noticeKeys.detail(id), queryFn: () => fetchNotice(id) })
}

/**
 * 쓰기(id가 null)·고치기가 끝나면 받은 상세로 바로 바꾸고 목록을 새로 받는다.
 * 고치기가 실패하면(대개 404: 그사이 다른 관리자가 지움) 상세도 새로 받는다.
 */
export function useSaveNotice(id: number | null) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: NoticeInput) =>
      id === null ? createNotice(input) : updateNotice(id, input),
    onSuccess: (notice) => {
      queryClient.setQueryData(noticeKeys.detail(notice.id), notice)
    },
    onError: () => {
      if (id !== null) void queryClient.invalidateQueries({ queryKey: noticeKeys.detail(id) })
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: noticeKeys.list })
    },
  })
}

/**
 * 지우면 목록을 새로 받는다. 404(그사이 다른 관리자가 지움)여도 마찬가지다.
 * 받아 둔 상세도 캐시에서 뺀다. 남겨 두면 뒤로 가기로 돌아왔을 때 지운 공지가 수정·삭제 버튼과 함께 잠깐 보인다.
 */
export function useDeleteNotice(id: number) {
  const queryClient = useQueryClient()
  const forget = () => queryClient.removeQueries({ queryKey: noticeKeys.detail(id), exact: true })
  return useMutation({
    mutationFn: () => deleteNotice(id),
    onSuccess: forget,
    onError: (error) => {
      if (getHttpStatus(error) === 404) forget()
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: noticeKeys.list })
    },
  })
}
