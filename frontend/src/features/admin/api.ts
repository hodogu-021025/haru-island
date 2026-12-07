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
  /** 섬 수 (IslandFacade.countIslands) */
  islands: number
  openReports: number | null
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
