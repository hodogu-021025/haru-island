import { apiClient } from '@/shared/api'

/**
 * 일정 하나 (specs/calendar.md "응답"). 종일이면 startDate·endDate, 아니면 startAt·endAt만 채워진다.
 * - startAt·endAt: ISO 시각 (UTC, 예: 2026-12-12T10:00:00Z). 화면에는 브라우저 현지 시간으로 보여 준다.
 * - startDate·endDate: 'YYYY-MM-DD'. endDate는 일정에 포함되지 않는 다음 날 (12월 5일 하루는 12-05 ~ 12-06)
 */
export type Schedule = {
  id: number
  title: string
  allDay: boolean
  startAt: string | null
  endAt: string | null
  startDate: string | null
  endDate: string | null
  authorId: number
  /** 작성자 닉네임. 섬을 나갔으면 "나간 섬원", 탈퇴했으면 "탈퇴한 사용자" */
  authorName: string
  /** 내가 고칠 수 있는지 (작성자만). false면 수정 버튼을 숨긴다 */
  editable: boolean
  /** 내가 지울 수 있는지 (작성자 + 섬장). false면 삭제 버튼을 숨긴다 */
  deletable: boolean
}

/**
 * 일정 추가·수정 요청 (specs/calendar.md "요청"). 수정도 모든 값을 다시 보낸다.
 * AI 일정 초안 응답과 같은 모양이라, 확인 화면의 값을 그대로 보낼 수 있다.
 */
export type ScheduleInput = {
  title: string
  allDay: boolean
  startAt: string | null
  endAt: string | null
  startDate: string | null
  endDate: string | null
}

/** 기간 안의 일정. from·to는 'YYYY-MM-DD'이고 to는 포함하지 않는다 (최대 62일). */
export async function fetchSchedules(
  islandId: number,
  from: string,
  to: string,
): Promise<Schedule[]> {
  const { data } = await apiClient.get<{ items: Schedule[] }>(`/islands/${islandId}/schedules`, {
    params: { from, to },
  })
  return data.items
}

export async function createSchedule(islandId: number, input: ScheduleInput): Promise<Schedule> {
  const { data } = await apiClient.post<Schedule>(`/islands/${islandId}/schedules`, input)
  return data
}

export async function updateSchedule(
  islandId: number,
  scheduleId: number,
  input: ScheduleInput,
): Promise<Schedule> {
  const { data } = await apiClient.patch<Schedule>(
    `/islands/${islandId}/schedules/${scheduleId}`,
    input,
  )
  return data
}

export async function deleteSchedule(islandId: number, scheduleId: number): Promise<void> {
  await apiClient.delete(`/islands/${islandId}/schedules/${scheduleId}`)
}
