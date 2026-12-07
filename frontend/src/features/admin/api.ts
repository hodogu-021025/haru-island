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

/** 대시보드 숫자 (GET /api/admin/stats). 아직 셀 수 없는 값은 null이다. */
export type AdminStats = {
  /** 탈퇴 회원을 뺀 가입자 수 */
  members: number
  /** 오늘(한국 날짜) 가입자 수 */
  todaySignups: number
  todayVisitors: number | null
  islands: number | null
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
