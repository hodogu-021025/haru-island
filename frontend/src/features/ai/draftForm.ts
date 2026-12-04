import { toDateString } from '@/shared/lib'
import type { ScheduleDraft } from './api'

/**
 * 확인 화면의 입력값. 날짜·시각은 <input>이 쓰는 브라우저 현지 시간 문자열이다.
 * - 시간 일정: start·end = 'YYYY-MM-DDTHH:mm' (datetime-local)
 * - 종일 일정: start·end = 'YYYY-MM-DD'. 화면에서는 끝 날짜를 포함해서 보여 준다 (12/12~12/13 이틀)
 */
export type DraftForm = {
  title: string
  allDay: boolean
  start: string
  end: string
}

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

function toDateTimeLocal(date: Date): string {
  return `${toDateString(date)}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

/** 'YYYY-MM-DD'를 현지 날짜 자정으로 읽는다. new Date('YYYY-MM-DD')는 UTC로 읽혀서 쓰지 않는다. */
function parseDate(value: string): Date {
  const [year = 0, month = 1, day = 1] = value.split('-').map(Number)
  return new Date(year, month - 1, day)
}

function addDays(value: string, days: number): string {
  const date = parseDate(value)
  date.setDate(date.getDate() + days)
  return toDateString(date)
}

export function draftToForm(draft: ScheduleDraft): DraftForm {
  if (draft.allDay && draft.startDate && draft.endDate) {
    // 서버의 endDate는 포함하지 않는 다음 날이라, 화면에서는 하루 빼서 보여 준다.
    return {
      title: draft.title,
      allDay: true,
      start: draft.startDate,
      end: addDays(draft.endDate, -1),
    }
  }
  const start = draft.startAt ? new Date(draft.startAt) : new Date()
  const end = draft.endAt ? new Date(draft.endAt) : new Date(start.getTime() + 60 * 60 * 1000)
  return {
    title: draft.title,
    allDay: false,
    start: toDateTimeLocal(start),
    end: toDateTimeLocal(end),
  }
}

/** 종일 여부를 바꿀 때 날짜·시각 입력값을 서로 맞는 모양으로 바꾼다. */
export function toggleAllDay(form: DraftForm, allDay: boolean): DraftForm {
  if (form.allDay === allDay) return form
  if (allDay) {
    return { ...form, allDay, start: form.start.slice(0, 10), end: form.end.slice(0, 10) }
  }
  return { ...form, allDay, start: `${form.start}T09:00`, end: `${form.end}T10:00` }
}

/** 확인 화면 입력값 검사. 문제가 없으면 null. */
export function validateForm(form: DraftForm): string | null {
  if (!form.title.trim()) return '제목을 입력해 주세요.'
  if (!form.start || !form.end) return '시작과 끝을 모두 골라 주세요.'
  if (form.allDay ? form.end < form.start : form.end <= form.start) {
    return '끝이 시작보다 뒤여야 해요.'
  }
  return null
}

/**
 * 확인 화면 입력값을 일정 생성 API에 보낼 모양으로 바꾼다 (캘린더 기능이 생기면 [등록]에서 씀).
 * 시각은 UTC ISO 문자열, 종일 일정의 endDate는 포함하지 않는 다음 날로 되돌린다.
 */
export function formToSchedule(form: DraftForm): ScheduleDraft {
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
