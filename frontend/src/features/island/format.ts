import { getApiError } from '@/shared/api'

/** 서버가 준 한국어 메시지를 그대로 보여 준다. 응답이 없으면 (네트워크 오류) 일반 문구. */
export function errorMessage(error: unknown): string {
  return getApiError(error)?.message ?? '잠시 후 다시 시도해 주세요.'
}

/** ISO 시각을 브라우저 현지 날짜로 (예: 12월 14일). */
export function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString('ko-KR', { month: 'long', day: 'numeric' })
}

/** 프로필 동그라미 색. 같은 사람은 늘 같은 색이 되도록 회원 번호로 고른다. */
const AVATAR_COLORS = ['#2f9e77', '#7b93db', '#e8a33d', '#d96c8a', '#5bb5c9', '#9b7bd4']

export function avatarColor(userId: number): string {
  return AVATAR_COLORS[userId % AVATAR_COLORS.length] ?? '#52606d'
}

/** 프로필 동그라미에 넣을 첫 글자. */
export function initial(nickname: string): string {
  return Array.from(nickname.trim())[0]?.toUpperCase() ?? '?'
}
