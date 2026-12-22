/** 상점 화면 여러 곳이 함께 쓰는 날짜 형식 (예: 2026. 12. 15.) */
export const dateFormat = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'medium' })

/** 조개 수량과 가격의 숫자 형식 (예: 1,000) */
export const number = new Intl.NumberFormat('ko-KR')

/** 새로 그려진 알림 문구로 초점을 옮긴다. 화면 낭독기와 키보드 사용자가 결과를 바로 듣고 그 자리에서 이어 간다. */
export function focusOnMount(element: HTMLElement | null) {
  element?.focus()
}
