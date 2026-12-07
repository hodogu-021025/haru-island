import { getApiError } from '@/shared/api'

/** 서버가 준 한국어 메시지를 그대로 보여 준다. 응답이 없으면 (네트워크 오류) 일반 문구. */
export function errorMessage(error: unknown): string {
  return getApiError(error)?.message ?? '잠시 후 다시 시도해 주세요.'
}

/** ISO 시각을 브라우저 현지 날짜로 (예: 12. 14.). */
export function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString('ko-KR', { month: 'numeric', day: 'numeric' })
}
