import { useEffect, useState } from 'react'
import { CalendarModal } from '@/features/calendar'
import { apiClient } from '@/shared/api'
import { setDraftSource, type DraftSource } from './api'
import { AiWindow } from './AiWindow'

const SOURCES: { value: DraftSource; label: string }[] = [
  { value: 'real', label: '실제 API (로그인 토큰·섬 멤버 필요)' },
  { value: 'success', label: '가짜: 성공 (내일 저녁 7시 초안)' },
  { value: 422, label: '가짜: 422 AI_PARSE_FAILED' },
  { value: 429, label: '가짜: 429 TOO_MANY_REQUESTS' },
  { value: 503, label: '가짜: 503 AI_UNAVAILABLE' },
]

/**
 * 개발용 화면 (http://localhost:5173/dev/ai). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 */
export function DevPage() {
  const [open, setOpen] = useState(false)
  const [source, setSource] = useState<DraftSource>('real')
  const [islandId, setIslandId] = useState(1)
  // 로그인 기능이 apiClient에 토큰을 붙이기 전까지, 실제 API를 확인할 때만 쓰는 임시 칸. 저장하지 않는다.
  const [token, setToken] = useState('')
  const [connectFallback, setConnectFallback] = useState(false)
  // 3D 연동 뒤처럼 캘린더 모달을 실제로 띄운다. title이 있으면 새 일정 입력 화면으로 연다.
  const [calendar, setCalendar] = useState<{ title?: string; date?: string } | null>(null)

  const changeSource = (value: string) => {
    const next = SOURCES.find((item) => String(item.value) === value)?.value ?? 'real'
    setSource(next)
    setDraftSource(next)
  }

  // 화면을 떠나면 실제 API로 되돌린다.
  useEffect(() => () => setDraftSource('real'), [])

  // 이 화면에 있는 동안만 요청에 토큰을 붙이고, 떠나면 뗀다.
  useEffect(() => {
    const trimmed = token.trim()
    if (!trimmed) return
    const id = apiClient.interceptors.request.use((config) => {
      config.headers.Authorization = `Bearer ${trimmed}`
      return config
    })
    return () => apiClient.interceptors.request.eject(id)
  }, [token])

  return (
    <main style={{ display: 'grid', gap: 12, maxWidth: 560, padding: 24 }}>
      <h1 style={{ margin: 0 }}>AI 섬지기 개발 화면 (음성으로 일정 만들기·물어보기)</h1>
      <p style={{ margin: 0, color: '#52606d' }}>
        음성 인식은 Chrome·Edge에서 확인하세요. 실제 API는 로그인 응답의 Access Token과 내가 속한 섬
        번호가 필요합니다.
      </p>

      <label>
        AI 응답{' '}
        <select value={String(source)} onChange={(event) => changeSource(event.target.value)}>
          {SOURCES.map((item) => (
            <option key={item.value} value={String(item.value)}>
              {item.label}
            </option>
          ))}
        </select>
      </label>

      {source === 'real' && (
        <>
          <label>
            섬 번호{' '}
            <input
              type="number"
              min={1}
              value={islandId}
              onChange={(event) => setIslandId(Math.max(1, Number(event.target.value) || 1))}
              style={{ width: 80 }}
            />
          </label>
          <label>
            Access Token (임시, 저장 안 함){' '}
            <input
              type="password"
              value={token}
              onChange={(event) => setToken(event.target.value)}
              autoComplete="off"
              style={{ width: 280 }}
            />
          </label>
        </>
      )}

      <label>
        <input
          type="checkbox"
          checked={connectFallback}
          onChange={(event) => setConnectFallback(event.target.checked)}
        />{' '}
        캘린더 모달 연결 (3D 연동 후 모습: 실패하면 캘린더가 열리고, 조회 답에 [캘린더에서 보기])
      </label>

      <div style={{ display: 'flex', gap: 8 }}>
        <button type="button" onClick={() => setOpen(true)}>
          AI 버튼 (AI 창 열기)
        </button>
        <button
          type="button"
          onClick={() => localStorage.removeItem('haru.ai.notice-confirmed.v1')}
        >
          첫 사용 안내 다시 보기
        </button>
      </div>

      <AiWindow
        open={open}
        islandId={islandId}
        onClose={() => setOpen(false)}
        onFallbackToScheduleForm={connectFallback ? (title) => setCalendar({ title }) : undefined}
        onOpenCalendar={connectFallback ? (date) => setCalendar({ date }) : undefined}
      />

      <CalendarModal
        open={calendar !== null}
        islandId={islandId}
        onClose={() => setCalendar(null)}
        newScheduleTitle={calendar?.title}
        initialDate={calendar?.date}
      />
    </main>
  )
}
