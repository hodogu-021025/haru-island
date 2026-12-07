import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { deleteDailyRecord, fetchDailyRecords, putDailyRecord, type DailyRecordInput } from './api'

/** 하루 기록 쿼리 키. 나만 보는 기록이라 섬과 상관없이 회원 하나의 기록이다. */
export const dailyRecordKeys = {
  all: ['dailyRecords'] as const,
  range: (from: string, to: string) => ['dailyRecords', from, to] as const,
}

/** 기간 안의 내 기록. range가 null이거나 enabled가 false면 불러오지 않는다. */
export function useDailyRecords(range: { from: string; to: string } | null, enabled = true) {
  return useQuery({
    queryKey: dailyRecordKeys.range(range?.from ?? '', range?.to ?? ''),
    queryFn: () => fetchDailyRecords(range?.from ?? '', range?.to ?? ''),
    enabled: enabled && range !== null,
    placeholderData: keepPreviousData,
  })
}

export function usePutDailyRecord() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ date, input }: { date: string; input: DailyRecordInput }) =>
      putDailyRecord(date, input),
    onSettled: () => queryClient.invalidateQueries({ queryKey: dailyRecordKeys.all }),
  })
}

export function useDeleteDailyRecord() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (date: string) => deleteDailyRecord(date),
    onSettled: () => queryClient.invalidateQueries({ queryKey: dailyRecordKeys.all }),
  })
}
