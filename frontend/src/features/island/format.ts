import { getApiError } from '@/shared/api'

/** 서버가 준 한국어 메시지를 그대로 보여 준다. 응답이 없으면 (네트워크 오류) 일반 문구. */
export function errorMessage(error: unknown): string {
  return getApiError(error)?.message ?? '잠시 후 다시 시도해 주세요.'
}

/** ISO 시각을 브라우저 현지 날짜로 (예: 12월 14일). */
export function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString('ko-KR', { month: 'long', day: 'numeric' })
}

/**
 * 프로필 동그라미 색 (옅은 바탕, 진한 글자). 캘린더 창의 잔디·하늘·호박색 톤에 맞췄다.
 * 같은 사람은 늘 같은 색이 되도록 회원 번호로 고른다.
 */
const AVATAR_COLORS = [
  { background: '#e7f0e9', color: '#2a5a3a' },
  { background: '#e8f1f6', color: '#2c5770' },
  { background: '#fbf0e0', color: '#8a5414' },
  { background: '#f6e9ee', color: '#8a3d5c' },
  { background: '#eeebf6', color: '#4f4590' },
  { background: '#e6f2f0', color: '#2d6660' },
] as const

export function avatarStyle(userId: number): { background: string; color: string } {
  return AVATAR_COLORS[userId % AVATAR_COLORS.length] ?? AVATAR_COLORS[0]
}

/** 프로필 동그라미에 넣을 첫 글자. */
export function initial(nickname: string): string {
  return Array.from(nickname.trim())[0]?.toUpperCase() ?? '?'
}
