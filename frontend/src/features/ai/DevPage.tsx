import { useState } from 'react'
import { setFakeScenario, type FakeScenario } from './api'
import { AiWindow } from './AiWindow'

const SCENARIOS: { value: FakeScenario; label: string }[] = [
  { value: 'success', label: '성공 (내일 저녁 7시 초안)' },
  { value: 422, label: '422 AI_PARSE_FAILED' },
  { value: 429, label: '429 TOO_MANY_REQUESTS' },
  { value: 503, label: '503 AI_UNAVAILABLE' },
]

/**
 * 개발용 화면 (http://localhost:5173/dev/ai). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 */
export function DevPage() {
  const [open, setOpen] = useState(false)
  const [scenario, setScenario] = useState<FakeScenario>('success')
  const [connectFallback, setConnectFallback] = useState(false)
  const [fallbackTitle, setFallbackTitle] = useState<string | null>(null)

  const changeScenario = (value: string) => {
    const next = SCENARIOS.find((item) => String(item.value) === value)?.value ?? 'success'
    setScenario(next)
    setFakeScenario(next)
  }

  return (
    <main style={{ display: 'grid', gap: 12, maxWidth: 560, padding: 24 }}>
      <h1 style={{ margin: 0 }}>AI 섬지기 개발 화면 (음성으로 일정 만들기·물어보기)</h1>
      <p style={{ margin: 0, color: '#52606d' }}>
        백엔드 초안 API가 생기기 전이라 가짜 응답을 씁니다. 음성 인식은 Chrome·Edge에서 확인하세요.
      </p>

      <label>
        가짜 초안 결과{' '}
        <select value={String(scenario)} onChange={(event) => changeScenario(event.target.value)}>
          {SCENARIOS.map((item) => (
            <option key={item.value} value={String(item.value)}>
              {item.label}
            </option>
          ))}
        </select>
      </label>

      <label>
        <input
          type="checkbox"
          checked={connectFallback}
          onChange={(event) => setConnectFallback(event.target.checked)}
        />{' '}
        실패 시 일반 일정 추가 화면 연결됨으로 가정 (3D 연동 후 모습)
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

      {fallbackTitle !== null && (
        <p style={{ margin: 0 }}>
          일반 일정 추가 화면이 열렸다고 가정합니다. 제목 칸: “{fallbackTitle}”
        </p>
      )}

      <AiWindow
        open={open}
        islandId={1}
        onClose={() => setOpen(false)}
        onFallbackToScheduleForm={connectFallback ? setFallbackTitle : undefined}
      />
    </main>
  )
}
