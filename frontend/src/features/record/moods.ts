import type { Mood } from './api'

/** 고를 수 있는 기분 6개와 이모지. 순서대로 보여 준다. 서버의 Mood와 같은 값이어야 한다. */
export const MOODS: readonly { mood: Mood; emoji: string; label: string }[] = [
  { mood: 'GREAT', emoji: '😆', label: '아주 좋음' },
  { mood: 'GOOD', emoji: '🙂', label: '좋음' },
  { mood: 'OKAY', emoji: '😐', label: '그저 그럼' },
  { mood: 'TIRED', emoji: '😪', label: '피곤함' },
  { mood: 'SAD', emoji: '😢', label: '슬픔' },
  { mood: 'ANGRY', emoji: '😠', label: '화남' },
]

export function moodInfo(mood: Mood) {
  return MOODS.find((item) => item.mood === mood) ?? MOODS[2]!
}

/** 한 줄 최대 길이. 서버의 DailyRecord.CONTENT_MAX_LENGTH와 같다. */
export const CONTENT_MAX_LENGTH = 100

/** 서버와 같은 기준의 길이: 앞뒤 공백을 빼고 글자(코드 포인트) 수로 센다 (이모지 1자). */
export function contentLength(content: string): number {
  return [...content.trim()].length
}

const seoulDateParts = new Intl.DateTimeFormat('en-US', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
})

/** 한국 날짜 'YYYY-MM-DD'. 지역 표기 순서에 기대지 않고 연·월·일을 따로 꺼내 붙인다. */
function seoulDateString(now: Date): string {
  const parts = seoulDateParts.formatToParts(now)
  const part = (type: Intl.DateTimeFormatPartTypes) =>
    parts.find((item) => item.type === type)?.value ?? ''
  return `${part('year')}-${part('month')}-${part('day')}`
}

/**
 * 기록을 쓸 수 있는 날짜인지 (오늘과 지난 날짜). 서버와 같이 한국 날짜로 판단해, 다른 시간대의 브라우저에서도 결과가 같다.
 * 'YYYY-MM-DD'끼리는 글자 순서가 날짜 순서와 같다.
 */
export function isWritableDate(date: string, now: Date = new Date()): boolean {
  return date <= seoulDateString(now)
}
