import { addDays, formatDate, parseDate, titleLength } from './scheduleForm'
import type { Trip, TripInput } from './tripApi'

/** 여행 제목 최대 길이. 서버의 Trip.TITLE_MAX_LENGTH와 같다. */
export const TRIP_TITLE_MAX_LENGTH = 50
/** 여행 최대 일수. 서버의 Trip.MAX_DAYS와 같다. */
export const TRIP_MAX_DAYS = 30
/** 장소 메모 최대 길이. 서버의 TripPlace.MEMO_MAX_LENGTH와 같다. */
export const PLACE_MEMO_MAX_LENGTH = 100

/** 여행 만들기·고치기 화면의 입력값. 화면에서는 마지막 날을 포함해서 고른다 (12/5~12/6 이틀). */
export type TripForm = { title: string; start: string; lastDay: string }

export type TripFormError = { field: 'title' | 'period'; message: string }

export function newTripForm(start: string): TripForm {
  return { title: '', start, lastDay: addDays(start, 1) }
}

export function tripToForm(trip: Trip): TripForm {
  return { title: trip.title, start: trip.startDate, lastDay: addDays(trip.endDate, -1) }
}

/** 시작~마지막 날의 일수 (둘 다 포함). */
export function dayCountOf(start: string, lastDay: string): number {
  const days = (parseDate(lastDay).getTime() - parseDate(start).getTime()) / 86_400_000
  return Math.round(days) + 1
}

/** 서버로 보내기 전에 막을 수 있는 것만 미리 막는다. 최종 판단은 서버가 한다. */
export function validateTripForm(form: TripForm): TripFormError | null {
  const length = titleLength(form.title)
  if (length === 0) return { field: 'title', message: '여행 이름을 입력해 주세요' }
  if (length > TRIP_TITLE_MAX_LENGTH) {
    return { field: 'title', message: `여행 이름은 ${TRIP_TITLE_MAX_LENGTH}자 이하여야 합니다` }
  }
  if (!form.start || !form.lastDay) return { field: 'period', message: '날짜를 골라 주세요' }
  if (form.lastDay < form.start) {
    return { field: 'period', message: '마지막 날은 시작 날짜와 같거나 뒤여야 해요' }
  }
  if (dayCountOf(form.start, form.lastDay) > TRIP_MAX_DAYS) {
    return { field: 'period', message: `여행은 ${TRIP_MAX_DAYS}일까지 잡을 수 있어요` }
  }
  return null
}

/** 서버 요청 모양으로. endDate는 마지막 날의 다음 날이다. */
export function tripFormToInput(form: TripForm): TripInput {
  return { title: form.title.trim(), startDate: form.start, endDate: addDays(form.lastDay, 1) }
}

/** "12월 5일 (토) ~ 12월 6일 (일) · 2일" */
export function formatTripPeriod(trip: Pick<Trip, 'startDate' | 'endDate' | 'dayCount'>): string {
  const last = addDays(trip.endDate, -1)
  const days = `${trip.dayCount}일`
  return trip.startDate === last
    ? `${formatDate(trip.startDate)} · ${days}`
    : `${formatDate(trip.startDate)} ~ ${formatDate(last)} · ${days}`
}

/** 출발이 이만큼(일) 남았으면 곧 떠나는 여행으로 더 눈에 띄게 보여 준다. */
export const TRIP_SOON_DAYS = 3

export type TripTiming =
  | { kind: 'upcoming'; label: string; soon: boolean }
  /** dayText: "3일 중 2일째". progress: 여행 기간 중 오늘까지 지난 비율 (첫날 1/일수, 마지막 날 1) */
  | { kind: 'ongoing'; label: string; dayText: string; progress: number }
  | { kind: 'past'; label: string }

/**
 * 오늘('YYYY-MM-DD')을 기준으로 여행이 언제인지: 시작 전이면 "D-3"(내일이면 "D-1"), 기간 안이면 "여행 중"("3일 중 2일째"), 끝났으면 "지난 여행".
 * endDate는 여행에 포함되지 않는 다음 날이다.
 */
export function tripTiming(trip: Pick<Trip, 'startDate' | 'endDate'>, today: string): TripTiming {
  if (today >= trip.endDate) return { kind: 'past', label: '지난 여행' }
  if (today >= trip.startDate) {
    const days = dayCountOf(trip.startDate, addDays(trip.endDate, -1))
    const nth = dayCountOf(trip.startDate, today)
    return {
      kind: 'ongoing',
      label: '여행 중',
      dayText: `${days}일 중 ${nth}일째`,
      progress: nth / days,
    }
  }
  const left = dayCountOf(today, trip.startDate) - 1
  return { kind: 'upcoming', label: `D-${left}`, soon: left <= TRIP_SOON_DAYS }
}
