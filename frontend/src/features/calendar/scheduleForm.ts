import { toDateString } from '@/shared/lib'
import type { Schedule, ScheduleInput } from './api'

/** 일정 제목 최대 길이. 서버의 Schedule.TITLE_MAX_LENGTH와 같다. */
export const TITLE_MAX_LENGTH = 50

/**
 * 일정 추가·수정 화면의 입력값. 날짜·시각은 <input>이 쓰는 브라우저 현지 시간 문자열이다.
 * - 시간 일정: start·end = 'YYYY-MM-DDTHH:mm' (datetime-local)
 * - 종일 일정: start·end = 'YYYY-MM-DD'. 화면에서는 끝 날짜를 포함해서 보여 준다 (12/12~12/13 이틀)
 */
export type ScheduleForm = {
  title: string
  allDay: boolean
  start: string
  end: string
  /** 종일로 바꾸기 전의 시각('HH:mm'). 종일을 다시 끄면 이 시각으로 되돌린다. */
  savedTimes: { start: string; end: string } | null
}

export type FormError = { field: 'title' | 'period'; message: string }

const DEFAULT_TIMES = { start: '09:00', end: '10:00' }

/**
 * 서버와 같은 기준의 제목 길이: 앞뒤 공백을 빼고 글자(코드 포인트) 수로 센다.
 * <input maxLength>는 이모지를 2자로 세서 쓰지 않는다.
 */
export function titleLength(title: string): number {
  return [...title.trim()].length
}

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

function toDateTimeLocal(date: Date): string {
  return `${toDateString(date)}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

/** 'YYYY-MM-DD'를 현지 날짜 자정으로 읽는다. new Date('YYYY-MM-DD')는 UTC로 읽혀서 쓰지 않는다. */
export function parseDate(value: string): Date {
  const [year = 0, month = 1, day = 1] = value.split('-').map(Number)
  return new Date(year, month - 1, day)
}

export function addDays(value: string, days: number): string {
  const date = parseDate(value)
  date.setDate(date.getDate() + days)
  return toDateString(date)
}

/**
 * 달력에서 고른 날짜로 새 일정 입력값을 만든다. endExclusive는 고른 마지막 날의 다음 날이다 (FullCalendar와 서버가 같은 규칙).
 * 하루만 고르면 시간 일정(09:00~10:00), 여러 날을 고르면 종일 일정으로 시작한다.
 */
export function newScheduleForm(startDate: string, endExclusive: string, title = ''): ScheduleForm {
  const lastDay = addDays(endExclusive, -1)
  if (lastDay > startDate) {
    return { title, allDay: true, start: startDate, end: lastDay, savedTimes: null }
  }
  return {
    title,
    allDay: false,
    start: `${startDate}T${DEFAULT_TIMES.start}`,
    end: `${startDate}T${DEFAULT_TIMES.end}`,
    savedTimes: null,
  }
}

export function scheduleToForm(schedule: Schedule): ScheduleForm {
  if (schedule.allDay && schedule.startDate && schedule.endDate) {
    // 서버의 endDate는 포함하지 않는 다음 날이라, 화면에서는 하루 빼서 보여 준다.
    return {
      title: schedule.title,
      allDay: true,
      start: schedule.startDate,
      end: addDays(schedule.endDate, -1),
      savedTimes: null,
    }
  }
  return {
    title: schedule.title,
    allDay: false,
    start: schedule.startAt ? toDateTimeLocal(new Date(schedule.startAt)) : '',
    end: schedule.endAt ? toDateTimeLocal(new Date(schedule.endAt)) : '',
    savedTimes: null,
  }
}

/** 'YYYY-MM-DD' 날짜에 'HH:mm' 시각을 붙인다. 날짜가 비어 있으면 빈 값 그대로 둔다. */
function withTime(date: string, time: string): string {
  return date ? `${date}T${time}` : ''
}

/** 종일 여부를 바꿀 때 날짜·시각 입력값을 서로 맞는 모양으로 바꾼다. */
export function toggleAllDay(form: ScheduleForm, allDay: boolean): ScheduleForm {
  if (form.allDay === allDay) return form
  if (allDay) {
    return {
      ...form,
      allDay,
      start: form.start.slice(0, 10),
      end: form.end.slice(0, 10),
      savedTimes: {
        start: form.start.slice(11, 16) || DEFAULT_TIMES.start,
        end: form.end.slice(11, 16) || DEFAULT_TIMES.end,
      },
    }
  }
  const times = form.savedTimes ?? DEFAULT_TIMES
  return {
    ...form,
    allDay,
    start: withTime(form.start, times.start),
    end: withTime(form.end, times.end),
  }
}

/** 보내기 전 입력값 검사. 서버도 같은 규칙으로 다시 검사한다. 문제가 없으면 null. */
export function validateScheduleForm(form: ScheduleForm): FormError | null {
  const length = titleLength(form.title)
  if (length === 0) return { field: 'title', message: '제목을 입력해 주세요.' }
  if (length > TITLE_MAX_LENGTH) {
    return { field: 'title', message: `제목은 ${TITLE_MAX_LENGTH}자까지 쓸 수 있어요.` }
  }
  // 서버가 줄바꿈 든 제목을 400으로 막는다. <input>은 줄바꿈을 보여 주지 않아 붙여 넣은 글자에 숨어 있을 수 있다.
  if (/[\n\v\f\r\u0085\u2028\u2029]/.test(form.title)) {
    return { field: 'title', message: '제목은 줄바꿈 없이 한 줄로 써 주세요.' }
  }
  if (!form.start || !form.end) return { field: 'period', message: '시작과 끝을 모두 골라 주세요.' }
  if (form.allDay ? form.end < form.start : form.end <= form.start) {
    return { field: 'period', message: '끝이 시작보다 뒤여야 해요.' }
  }
  return null
}

/**
 * 입력값을 일정 API에 보낼 모양으로 바꾼다. 시각은 UTC ISO 문자열, 종일 일정의 endDate는 포함하지 않는 다음 날로 되돌린다.
 * validateScheduleForm을 통과한 값만 넘긴다 (빈 날짜는 Invalid Date가 된다).
 */
export function formToInput(form: ScheduleForm): ScheduleInput {
  if (form.allDay) {
    return {
      title: form.title.trim(),
      allDay: true,
      startAt: null,
      endAt: null,
      startDate: form.start,
      endDate: addDays(form.end, 1),
    }
  }
  return {
    title: form.title.trim(),
    allDay: false,
    startAt: new Date(form.start).toISOString(),
    endAt: new Date(form.end).toISOString(),
    startDate: null,
    endDate: null,
  }
}

const dateFormat = new Intl.DateTimeFormat('ko-KR', {
  month: 'long',
  day: 'numeric',
  weekday: 'short',
})
const dateTimeFormat = new Intl.DateTimeFormat('ko-KR', {
  month: 'long',
  day: 'numeric',
  weekday: 'short',
  hour: 'numeric',
  minute: '2-digit',
})
const timeFormat = new Intl.DateTimeFormat('ko-KR', { hour: 'numeric', minute: '2-digit' })

/** 일정 기간을 읽기 좋은 문장으로 (브라우저 현지 시간). 예: "12월 5일 (금) 하루 종일", "12월 5일 (금) 오후 7:00 ~ 오후 9:00" */
export function formatPeriod(schedule: Schedule): string {
  if (schedule.allDay && schedule.startDate && schedule.endDate) {
    const first = parseDate(schedule.startDate)
    const last = parseDate(addDays(schedule.endDate, -1))
    const firstText = dateFormat.format(first)
    return first.getTime() === last.getTime()
      ? `${firstText} 하루 종일`
      : `${firstText} ~ ${dateFormat.format(last)}`
  }
  if (!schedule.startAt || !schedule.endAt) return ''
  const start = new Date(schedule.startAt)
  const end = new Date(schedule.endAt)
  const endText =
    toDateString(start) === toDateString(end) ? timeFormat.format(end) : dateTimeFormat.format(end)
  return `${dateTimeFormat.format(start)} ~ ${endText}`
}

/** 'YYYY-MM-DD'를 "12월 5일 (토)"처럼. */
export function formatDate(date: string): string {
  return dateFormat.format(parseDate(date))
}
