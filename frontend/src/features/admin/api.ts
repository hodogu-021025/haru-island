import { apiClient } from '@/shared/api'

export type Role = 'USER' | 'ADMIN'

/** GET /api/me 중 관리자 화면이 쓰는 값. 권한은 토큰이 아니라 DB 값이다 (specs/auth.md). */
export type AdminMe = {
  id: number
  nickname: string | null
  role: Role
}

/**
 * 관리자 화면에 들어올 수 있는지 판단할 내 정보.
 * 로그인 기능이 내 정보 훅을 내보내면 그것으로 바꾼다. 권한 판단은 서버(/api/admin/**는 ADMIN만)가 하고, 여기서는 화면만 가린다.
 */
export async function fetchAdminMe(): Promise<AdminMe> {
  const { data } = await apiClient.get<AdminMe>('/me')
  return data
}

/** 관리자 조치 종류 (specs/admin.md "조치 이력"). 서버의 AdminActionType과 같다. */
export type AdminActionType =
  | 'SUSPEND'
  | 'UNSUSPEND'
  | 'WARN'
  | 'REPORT_DISMISS'
  | 'MESSAGE_BLIND'
  | 'BANNED_WORD_ADD'
  | 'BANNED_WORD_DELETE'
  | 'NOTICE_CREATE'
  | 'NOTICE_UPDATE'
  | 'NOTICE_DELETE'
  | 'INQUIRY_ANSWER'
  | 'INQUIRY_STATUS_CHANGE'
  | 'REFUND'
  | 'CURRENCY_GRANT'
  | 'CURRENCY_REVOKE'
  | 'ROLE_CHANGE'
  | 'FORCE_DISCONNECT'

export type AdminTargetType =
  'USER' | 'REPORT' | 'CHAT_MESSAGE' | 'BANNED_WORD' | 'NOTICE' | 'INQUIRY' | 'PAYMENT'

export type AdminAction = {
  id: number
  /** UTC ISO 시각 */
  createdAt: string
  adminId: number
  adminName: string | null
  actionType: AdminActionType
  targetType: AdminTargetType
  targetId: number | null
  /** 대상이 회원일 때만 닉네임 */
  targetName: string | null
  reason: string | null
}

export type AdminActionPage = { items: AdminAction[]; hasMore: boolean }

/** 조치 이력 거르기. 날짜는 'YYYY-MM-DD'(한국 날짜), to는 포함하지 않는다. */
export type AdminActionFilter = {
  adminId?: number
  type?: AdminActionType
  targetUserId?: number
  from?: string
  to?: string
}

export const ACTION_PAGE_SIZE = 50

/** 조치 이력, 최근 것부터. 다음 쪽은 받은 마지막 id를 before로 넘긴다. */
export async function fetchAdminActions(
  filter: AdminActionFilter,
  before?: number,
): Promise<AdminActionPage> {
  const { data } = await apiClient.get<AdminActionPage>('/admin/actions', {
    params: { ...filter, before, size: ACTION_PAGE_SIZE },
  })
  return data
}

/** 대시보드 숫자 (GET /api/admin/stats). 아직 셀 수 없는 값은 null이다. */
export type AdminStats = {
  /** 탈퇴 회원을 뺀 가입자 수 */
  members: number
  /** 오늘(한국 날짜) 가입자 수 */
  todaySignups: number
  todayVisitors: number | null
  islands: number | null
  /** 처리 전인 신고 수 (섬 구분 없이 전체) */
  openReports: number
  openInquiries: number | null
  ai: {
    /** 오늘 AI 창에서 요청한 횟수 (막힌 호출 포함) */
    calls: number
    /** 오늘 Gemini에 보낸 요청 수 */
    providerRequests: number
    dailyLimit: number
    /** providerRequests ÷ dailyLimit × 100 */
    usagePercent: number
  }
}

export async function fetchAdminStats(): Promise<AdminStats> {
  const { data } = await apiClient.get<AdminStats>('/admin/stats')
  return data
}

/** 회원 상태 (users.status). 서버의 UserStatus와 같다. */
export type UserStatus = 'ACTIVE' | 'SUSPENDED' | 'WITHDRAWN'

export type AdminMember = {
  id: number
  /** 탈퇴한 회원은 "탈퇴한 사용자" */
  nickname: string
  role: Role
  status: UserStatus
  /** 정지 기한(UTC ISO). 정지가 아니거나 기한 없는 정지면 null */
  suspendedUntil: string | null
  /** 가입 시각(UTC ISO) */
  createdAt: string
}

export type AdminMemberPage = { items: AdminMember[]; hasMore: boolean }

export type AdminMemberDetail = AdminMember & {
  withdrawnAt: string | null
  /** 받은 경고 수 (회원이 확인했는지와 상관없이 전부) */
  warningCount: number
  /** 지금 속한 섬 수 (섬장인 내 섬 포함, 나간 섬 제외) */
  islandCount: number
}

/** 회원 검색. query는 닉네임 일부 또는 회원 번호. */
export type AdminMemberFilter = {
  query?: string
  status?: UserStatus
}

export const MEMBER_PAGE_SIZE = 50

/** 회원 목록, 최근 가입한 회원부터. 다음 쪽은 받은 마지막 id를 before로 넘긴다. */
export async function fetchAdminMembers(
  filter: AdminMemberFilter,
  before?: number,
): Promise<AdminMemberPage> {
  const { data } = await apiClient.get<AdminMemberPage>('/admin/members', {
    params: { ...filter, before, size: MEMBER_PAGE_SIZE },
  })
  return data
}

export async function fetchAdminMember(id: number): Promise<AdminMemberDetail> {
  const { data } = await apiClient.get<AdminMemberDetail>(`/admin/members/${id}`)
  return data
}

/** 정지 사유 최대 글자 수. 서버 검증과 같다. */
export const SUSPENSION_REASON_MAX_LENGTH = 200

/** 정지. days가 null이면 기한 없는 정지. 이미 정지 중이면 기한을 새 값으로 바꾼다. 바뀐 회원 상세를 돌려준다. */
export async function suspendAdminMember(
  id: number,
  input: { days: number | null; reason: string },
): Promise<AdminMemberDetail> {
  const { data } = await apiClient.post<AdminMemberDetail>(`/admin/members/${id}/suspension`, input)
  return data
}

/** 정지 해제. 정지 중이 아니어도 오류가 아니다. 바뀐 회원 상세를 돌려준다. */
export async function unsuspendAdminMember(id: number): Promise<AdminMemberDetail> {
  const { data } = await apiClient.delete<AdminMemberDetail>(`/admin/members/${id}/suspension`)
  return data
}

/** 현재 접속자 한 사람 (specs/admin.md "현재 접속자"). */
export type AdminSession = {
  userId: number
  /** 탈퇴한 회원은 "탈퇴한 사용자" */
  nickname: string | null
  /** 섬에 들어가기 전이면 null */
  islandId: number | null
  /** 섬에 들어가기 전이거나 섬이 지워졌으면 null */
  islandName: string | null
  /** false면 연결이 끊겼지만 섬에 남아 있거나(5초 퇴장 대기) 정리 전인 연결 */
  connected: boolean
  /** UTC ISO 시각. connected가 false면 null */
  connectedAt: string | null
}

/** 현재 접속자 목록. 최근 연결한 사람부터, 연결이 끊긴 사람은 맨 뒤. 쪽을 나누지 않는다. */
export async function fetchAdminSessions(): Promise<AdminSession[]> {
  const { data } = await apiClient.get<{ items: AdminSession[] }>('/admin/sessions')
  return data.items
}

/** 강제 접속 종료 (close 4008). 그사이 스스로 나갔으면 404. */
export async function disconnectAdminSession(userId: number): Promise<void> {
  await apiClient.delete(`/admin/sessions/${userId}`)
}
