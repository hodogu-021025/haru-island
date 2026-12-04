import { useMutation, useQueryClient } from '@tanstack/react-query'
import { createScheduleDraft, registerSchedule, type ScheduleDraft } from './api'

/** 일정 초안 만들기. 초안은 저장되지 않으므로 캐시를 무효화할 것이 없다. */
export function useCreateScheduleDraft(islandId: number) {
  return useMutation({
    mutationFn: (text: string) => createScheduleDraft(islandId, text),
  })
}

/**
 * 확인한 초안을 섬 일정으로 등록한다. 등록되면 캘린더가 쓰는 일정 목록 캐시를 다시 불러오게 한다.
 * 쿼리 키 ['schedules', islandId]는 specs/calendar.md "실시간 갱신"과 같다.
 */
export function useRegisterSchedule(islandId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (schedule: ScheduleDraft) => registerSchedule(islandId, schedule),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['schedules', islandId] }),
  })
}
