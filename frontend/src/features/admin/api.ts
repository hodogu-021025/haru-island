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
