import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  createSchedule,
  deleteSchedule,
  fetchSchedules,
  updateSchedule,
  type ScheduleInput,
} from './api'

/**
 * 일정 쿼리 키. 실시간 갱신 알림을 받으면 scheduleKeys.island(islandId)로 그 섬의 모든 기간을 다시 불러온다
 * (specs/calendar.md "실시간 갱신").
 */
export const scheduleKeys = {
  island: (islandId: number) => ['schedules', islandId] as const,
  range: (islandId: number, from: string, to: string) => ['schedules', islandId, from, to] as const,
}

/**
 * 일정·여행을 고치는 요청에 다는 키. 실시간 알림을 받았을 때 이 섬의 이 요청이 진행 중이면 다시 불러오기를 미룬다 (liveUpdates.ts).
 * 다른 기능의 요청(AI 섬지기 등)은 세지 않는다.
 */
export const calendarMutationKey = (islandId: number) => ['calendar', islandId] as const

/** 기간 안의 일정. 달을 넘길 때 새 달을 불러오는 동안 이전 달 일정을 그대로 보여 준다. */
export function useSchedules(islandId: number, range: { from: string; to: string } | null) {
  return useQuery({
    queryKey: scheduleKeys.range(islandId, range?.from ?? '', range?.to ?? ''),
    queryFn: () => fetchSchedules(islandId, range?.from ?? '', range?.to ?? ''),
    enabled: range !== null,
    placeholderData: keepPreviousData,
  })
}

/**
 * 일정 추가. AI 창의 [등록]도 이 훅을 쓴다 (@/features/calendar에서 내보냄).
 * 추가한 일정이 어느 기간에 걸칠지 모르므로 그 섬의 모든 기간을 다시 불러온다.
 */
export function useCreateSchedule(islandId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationKey: calendarMutationKey(islandId),
    mutationFn: (input: ScheduleInput) => createSchedule(islandId, input),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: scheduleKeys.island(islandId) }),
  })
}

export function useUpdateSchedule(islandId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationKey: calendarMutationKey(islandId),
    mutationFn: ({ scheduleId, input }: { scheduleId: number; input: ScheduleInput }) =>
      updateSchedule(islandId, scheduleId, input),
    // 실패해도 다시 불러온다: 403·404는 그 사이 권한이 바뀌었거나 남이 지운 경우라 화면을 서버에 맞춘다.
    onSettled: () => queryClient.invalidateQueries({ queryKey: scheduleKeys.island(islandId) }),
  })
}

export function useDeleteSchedule(islandId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationKey: calendarMutationKey(islandId),
    mutationFn: (scheduleId: number) => deleteSchedule(islandId, scheduleId),
    onSettled: () => queryClient.invalidateQueries({ queryKey: scheduleKeys.island(islandId) }),
  })
}
