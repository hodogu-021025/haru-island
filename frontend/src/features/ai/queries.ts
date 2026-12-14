import { useMutation } from '@tanstack/react-query'
import { askSchedules, createScheduleDraft } from './api'

/** 일정 초안 만들기. 초안은 저장되지 않으므로 캐시를 무효화할 것이 없다. 등록은 캘린더의 useCreateSchedule로 한다. */
export function useCreateScheduleDraft(islandId: number) {
  return useMutation({
    mutationFn: (text: string) => createScheduleDraft(islandId, text),
  })
}

/** 일정 물어보기. 읽기만 하므로 캐시를 무효화할 것이 없다. */
export function useAskSchedules(islandId: number) {
  return useMutation({
    mutationFn: (text: string) => askSchedules(islandId, text),
  })
}
