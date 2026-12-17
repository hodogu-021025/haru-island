import { apiClient } from '@/shared/api'

/** 한 번에 받는 채팅 기록 수. 서버 기본값과 같다 (ChatMessageController). */
const CHAT_PAGE_SIZE = 50

/**
 * 채팅 메시지 하나 (specs/chat.md "GET /api/islands/{islandId}/chat-messages 응답").
 *
 * content는 관리자가 가린 메시지면 "관리자가 가린 메시지입니다", 아니면 금칙어만 ***로 바꾼 내용이다.
 * 원문은 서버 밖으로 나오지 않는다.
 */
export type ChatMessage = {
  id: number
  senderId: number
  /** 탈퇴했으면 "탈퇴한 사용자" */
  senderName: string
  content: string
  blinded: boolean
  /** ISO 시각 */
  sentAt: string
}

/**
 * 섬의 채팅 기록. before 없이 부르면 최근 것부터 50개를, 오래된 것이 앞에 오게 준다.
 * 위로 더 보려면 지금 가진 것 중 가장 오래된 메시지의 id를 before에 준다.
 */
export async function fetchChatMessages(islandId: number, before?: number): Promise<ChatMessage[]> {
  const { data } = await apiClient.get<{ items: ChatMessage[] }>(
    `/islands/${islandId}/chat-messages`,
    { params: { before, size: CHAT_PAGE_SIZE } },
  )
  return data.items
}

/** 신고 대상 종류 (specs/admin.md "신고 대상은 저장되는 것만"). 근접 말풍선과 귓속말은 저장하지 않아 신고할 수 없다. */
export type ReportTargetType = 'USER' | 'CHAT_MESSAGE'

/** 신고 사유. 서버의 고정 목록과 같다 (ReportReason). */
export type ReportReason = 'ABUSE' | 'SPAM' | 'SEXUAL' | 'IMPERSONATION' | 'ETC'

/** 신고 설명의 글자 수 제한. 서버와 같다 (Report.DESCRIPTION_MAX_LENGTH). */
export const REPORT_DESCRIPTION_MAX_LENGTH = 500

export type ReportRequest = {
  targetType: ReportTargetType
  /** 회원 신고면 회원 id, 메시지 신고면 메시지 id */
  targetId: number
  reason: ReportReason
  /** 선택. 비워 두면 보내지 않는다 */
  description?: string
}

/** 신고를 넣는다. 고치거나 취소할 수 없다. 같은 대상을 다시 신고하면 409 ALREADY_REPORTED. */
export async function createReport(request: ReportRequest): Promise<void> {
  await apiClient.post('/reports', request)
}

/**
 * 내가 받은 경고 (specs/admin.md "내 경고").
 * 누가 신고했는지, 어느 신고 때문인지는 서버가 주지 않는다 (신고한 사람에게 되갚는 일을 막으려고).
 */
export type MyWarning = {
  id: number
  /** 관리자가 쓴 사유 */
  reason: string
  /** 확인한 시각 (ISO). 아직 확인하지 않았으면 null */
  confirmedAt: string | null
  /** ISO 시각 */
  createdAt: string
}

/** 아직 확인하지 않은 내 경고, 최근 것부터. 배너가 이것을 띄운다. */
export async function fetchUnconfirmedWarnings(): Promise<MyWarning[]> {
  const { data } = await apiClient.get<{ items: MyWarning[] }>('/me/warnings', {
    params: { unconfirmed: true },
  })
  return data.items
}

/** 경고를 확인한다. 경고가 없어지는 것은 아니고 배너만 사라진다. */
export async function confirmWarning(id: number): Promise<void> {
  await apiClient.post(`/me/warnings/${id}/confirm`)
}

/**
 * 내가 받은 경고 전부와 자동 정지 기준 (specs/admin.md "내 경고"). "받은 경고" 창이 이것을 보여 준다.
 * 기준은 서버 설정값이라 서버가 목록과 함께 준다.
 */
export type MyWarningList = {
  /** 최근 것부터. 확인한 것도 들어 있다 */
  items: MyWarning[]
  /** 경고가 이 수에 닿으면 자동으로 정지된다 */
  suspendAfter: number
  /** 자동 정지 기간 (일) */
  suspendDays: number
}

/** 내가 받은 경고 전부(최근 것부터)와 자동 정지 기준. */
export async function fetchMyWarnings(): Promise<MyWarningList> {
  const { data } = await apiClient.get<MyWarningList>('/me/warnings')
  return data
}
