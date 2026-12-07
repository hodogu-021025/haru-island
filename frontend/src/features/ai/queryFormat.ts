import type { QueriedSchedule } from './api'

/*
 * 일정 조회 답의 목록을 사람이 읽는 글자로 바꾼다. 시각은 브라우저 시간대로 보여 준다 (캘린더 모달과 같음).
 * 종일 일정의 endDate는 포함하지 않는 다음 날이라 하루를 빼서 보여 준다.
 */

const DAY = new Intl.DateTimeFormat('ko-KR', { month: 'numeric', day: 'numeric', weekday: 'short' })
const TIME = new Intl.DateTimeFormat('ko-KR', { hour: '2-digit', minute: '2-digit', hour12: false })

function parseDate(value: string): Date {
  // 'YYYY-MM-DD'를 그대로 new Date에 넣으면 UTC 0시가 되어 시간대에 따라 하루 전 날짜가 보인다.
  const [year, month, day] = value.split('-').map(Number)
  return new Date(year ?? 1970, (month ?? 1) - 1, day ?? 1)
}

function sameDay(a: Date, b: Date): boolean {
  return a.toDateString() === b.toDateString()
}

/** 예: "12. 11. (금) 15:00~16:00", "12. 20. (일) 종일", "12. 20. (일)~12. 22. (화) 종일". */
export function formatScheduleWhen(schedule: QueriedSchedule): string {
  if (schedule.allDay && schedule.startDate && schedule.endDate) {
    const start = parseDate(schedule.startDate)
    const last = parseDate(schedule.endDate)
    last.setDate(last.getDate() - 1)
    return sameDay(start, last)
      ? `${DAY.format(start)} 종일`
      : `${DAY.format(start)}~${DAY.format(last)} 종일`
  }
  if (schedule.startAt && schedule.endAt) {
    const start = new Date(schedule.startAt)
    const end = new Date(schedule.endAt)
    const endText = sameDay(start, end)
      ? TIME.format(end)
      : `${DAY.format(end)} ${TIME.format(end)}`
    return `${DAY.format(start)} ${TIME.format(start)}~${endText}`
  }
  return ''
}
