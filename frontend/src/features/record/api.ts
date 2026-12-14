import { apiClient } from '@/shared/api'

/** 기분 (specs/record.md "요청·응답"). 서버는 이름만 저장하고 이모지는 moods.ts에서 정한다. */
export type Mood = 'GREAT' | 'GOOD' | 'OKAY' | 'TIRED' | 'SAD' | 'ANGRY'

/** 하루 기록 하나. date는 'YYYY-MM-DD', content는 없으면 null. */
export type DailyRecord = {
  date: string
  mood: Mood
  content: string | null
}

export type DailyRecordInput = {
  mood: Mood
  content: string | null
}

/** 기간 안의 내 기록, 날짜 순. from·to는 'YYYY-MM-DD'이고 to는 포함하지 않는다 (최대 62일). */
export async function fetchDailyRecords(from: string, to: string): Promise<DailyRecord[]> {
  const { data } = await apiClient.get<{ items: DailyRecord[] }>('/me/daily-records', {
    params: { from, to },
  })
  return data.items
}

/** 그 날짜의 기록 쓰기·고치기 (같은 API). 오늘과 지난 날짜만 된다. */
export async function putDailyRecord(date: string, input: DailyRecordInput): Promise<DailyRecord> {
  const { data } = await apiClient.put<DailyRecord>(`/me/daily-records/${date}`, input)
  return data
}

/** 그 날짜의 기록 지우기. 없어도 성공한다. */
export async function deleteDailyRecord(date: string): Promise<void> {
  await apiClient.delete(`/me/daily-records/${date}`)
}
