import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { apiClient } from '@/shared/api'
import { toDateString } from '@/shared/lib'
import { DailyRecordPanel } from './DailyRecordPanel'
import { moodInfo } from './moods'
import { dailyRecordKeys, useDailyRecords } from './queries'

/**
 * 개발용 화면 (http://localhost:5173/dev/record). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 *
 * 프론트 로그인(토큰 보관·자동 첨부)이 생기기 전까지는 로그인 API로 받은 accessToken을 직접 넣는다.
 * 실제 화면은 캘린더 모달(/dev/calendar)의 날짜 칸과 날짜를 눌렀을 때 열리는 화면이다.
 */
export function DevPage() {
  const queryClient = useQueryClient()
  const [token, setToken] = useState('')
  const [date, setDate] = useState(() => toDateString(new Date()))
  const ready = token.trim() !== ''
  const range = ready && date ? monthRange(date) : null
  const records = useDailyRecords(range)

  useEffect(() => {
    const value = token.trim()
    if (value) apiClient.defaults.headers.common.Authorization = `Bearer ${value}`
    queryClient.removeQueries({ queryKey: dailyRecordKeys.all })
    return () => {
      delete apiClient.defaults.headers.common.Authorization
    }
  }, [token, queryClient])

  return (
    <main style={{ padding: 24, maxWidth: 480, display: 'grid', gap: 12 }}>
      <h1>하루 기록 개발 화면</h1>
      <label>
        accessToken{' '}
        <input
          value={token}
          onChange={(event) => setToken(event.target.value)}
          style={{ width: '100%' }}
        />
      </label>
      <label>
        날짜 <input type="date" value={date} onChange={(event) => setDate(event.target.value)} />
      </label>
      {ready && date && (
        <>
          <DailyRecordPanel
            date={date}
            record={records.data?.find((record) => record.date === date)}
            loading={records.isPending}
            loadFailed={records.isError}
          />
          <p>
            이 달의 기록:{' '}
            {(records.data ?? [])
              .map((record) => `${record.date.slice(8)}일 ${moodInfo(record.mood).emoji}`)
              .join(', ') || '없음'}
          </p>
        </>
      )}
    </main>
  )
}

/** 그 날짜가 있는 달의 1일 ~ 다음 달 1일. */
function monthRange(date: string): { from: string; to: string } {
  const [year, month] = date.split('-').map(Number) as [number, number]
  return {
    from: toDateString(new Date(year, month - 1, 1)),
    to: toDateString(new Date(year, month, 1)),
  }
}
