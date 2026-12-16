import { apiClient } from '@/shared/api'
import type { ReportReason, ReportTargetType } from './api'

/** 한 번에 받는 신고 수. 서버 기본값과 같다 (AdminReportController). */
const REPORT_PAGE_SIZE = 20

/** 신고 상태. OPEN은 아직 처리하지 않은 것, 나머지는 처리 결과다. */
export type ReportStatus = 'OPEN' | 'DISMISSED' | 'WARNED' | 'SUSPENDED'

/** 신고 처리 방법: 기각 / 경고 / 정지. */
export type ReportResolveAction = 'DISMISS' | 'WARN' | 'SUSPEND'

/**
 * 관리자가 보는 신고 하나 (specs/admin.md "GET /api/admin/reports").
 * 신고자가 누구인지는 관리자에게만 보인다. 경고를 받은 사람에게는 가지 않는다.
 */
export type AdminReport = {
  id: number
  targetType: ReportTargetType
  /** 회원 신고면 회원 id, 메시지 신고면 메시지 id */
  targetId: number
  reason: ReportReason
  /** 신고자가 쓴 설명. 안 썼으면 null */
  description: string | null
  /** 메시지 신고일 때 신고하는 순간 복사해 둔 원문. 회원 신고면 null */
  copiedContent: string | null
  status: ReportStatus
  reporterId: number
  reporterName: string
  /** 처리한 관리자. 처리 전이면 null */
  resolvedBy: number | null
  resolvedByName: string | null
  /** ISO 시각 */
  createdAt: string
  resolvedAt: string | null
}

export type AdminReportPage = { items: AdminReport[]; hasMore: boolean }

/** 신고 목록, 최근 것부터. status가 없으면 전체. 다음 쪽은 받은 마지막 id를 before로 넘긴다. */
export async function fetchAdminReports(
  status: ReportStatus | undefined,
  before?: number,
): Promise<AdminReportPage> {
  const { data } = await apiClient.get<AdminReportPage>('/admin/reports', {
    params: { status, before, size: REPORT_PAGE_SIZE },
  })
  return data
}

export type ReportResolveRequest = {
  action: ReportResolveAction
  /** 꼭 있어야 한다 (1~500자). 경고면 받는 사람에게 그대로 보이고, 기각·정지도 조치 이력에 남는다 */
  reason: string
  /** 정지 기간(일, 1~365). SUSPEND일 때만 보낸다 */
  suspendDays?: number
}

export type ReportResolveResult = {
  status: ReportStatus
  /** 경고가 설정한 횟수에 닿아 자동으로 정지까지 갔으면 true */
  autoSuspended: boolean
}

/** 신고를 처리한다. 이미 처리된 신고면 409 CONFLICT, 대상이 관리자면 403 ADMIN_TARGET_FORBIDDEN. */
export async function resolveReport(
  id: number,
  request: ReportResolveRequest,
): Promise<ReportResolveResult> {
  const { data } = await apiClient.post<ReportResolveResult>(
    `/admin/reports/${id}/resolve`,
    request,
  )
  return data
}

/** 서버의 금칙어 글자 수 제한과 같다 (BannedWord.WORD_MAX_LENGTH). */
export const BANNED_WORD_MAX_LENGTH = 50

/** 금칙어 하나 (관리자 화면). */
export type BannedWord = {
  id: number
  /** 저장된 모양 그대로 (앞뒤 공백을 뺀 소문자) */
  word: string
  /** 등록한 관리자. 처음부터 들어 있던 기본 금칙어면 null */
  createdBy: number | null
  /** ISO 시각 */
  createdAt: string
}

/** 금칙어 전부, 단어 순. 수가 많지 않아 서버가 쪽을 나누지 않는다. */
export async function fetchBannedWords(): Promise<BannedWord[]> {
  const { data } = await apiClient.get<{ items: BannedWord[] }>('/admin/banned-words')
  return data.items
}

/** 금칙어를 등록한다. 이미 있는 말이면 409 CONFLICT. */
export async function createBannedWord(word: string): Promise<BannedWord> {
  const { data } = await apiClient.post<BannedWord>('/admin/banned-words', { word })
  return data
}

/** 금칙어를 지운다. 이미 지워진 것이면 404 NOT_FOUND. */
export async function deleteBannedWord(id: number): Promise<void> {
  await apiClient.delete(`/admin/banned-words/${id}`)
}

/**
 * 전체 채팅 메시지를 가린다. 되돌리는 주소는 없다 (원문은 서버에 남는다. 신고 처리 근거).
 * 이미 가린 메시지여도 성공이고, 없는 메시지면 404 NOT_FOUND.
 */
export async function blindChatMessage(id: number): Promise<void> {
  await apiClient.post(`/admin/chat-messages/${id}/blind`)
}
