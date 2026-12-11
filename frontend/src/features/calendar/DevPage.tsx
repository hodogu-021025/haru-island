import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { dailyRecordKeys } from '@/features/record'
import { apiClient } from '@/shared/api'
import { startStomp, stopStomp, useStompStatus } from '@/shared/ws'
import { CalendarModal } from './CalendarModal'

/** 재발급 API를 이 화면에서는 쓰지 않는다. 토큰이 만료되면 새로 받아 넣는다. */
const NO_REFRESH = () => Promise.resolve(null)

/**
 * 개발용 화면 (http://localhost:5173/dev/calendar). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 *
 * 프론트 로그인(토큰 보관·자동 첨부)이 생기기 전까지는, 로그인 API(POST /api/auth/login)로 받은 accessToken과
 * 내 섬 번호를 직접 넣는다. 토큰은 이 화면이 열려 있는 동안만 apiClient에 붙이고, 화면을 떠나면 뗀다.
 * 같은 토큰으로 실시간 연결(STOMP)도 맺어서, 다른 창에서 고친 일정·여행이 바로 다시 불러와지는지 본다.
 */
export function DevPage() {
  const queryClient = useQueryClient()
  const stomp = useStompStatus()
  const [token, setToken] = useState('')
  const [islandIdText, setIslandIdText] = useState('1')
  const [modal, setModal] = useState<{ newScheduleTitle?: string } | null>(null)
  const islandId = Number(islandIdText)
  const ready = token.trim() !== '' && Number.isInteger(islandId) && islandId > 0

  useEffect(() => {
    const value = token.trim()
    if (value) apiClient.defaults.headers.common.Authorization = `Bearer ${value}`
    // 다른 사람으로 바꿔 넣었을 때 이전 사람의 editable·deletable이 남지 않게 한다.
    // 여행도 지운다: 만료된 토큰으로 받은 401이 남아 있으면 새 토큰을 넣어도 "로그인이 필요합니다"가 그대로 보인다.
    queryClient.removeQueries({ queryKey: ['schedules'] })
    queryClient.removeQueries({ queryKey: ['trips'] })
    queryClient.removeQueries({ queryKey: dailyRecordKeys.all })
    queryClient.removeQueries({ queryKey: ['trips'] })
    return () => {
      delete apiClient.defaults.headers.common.Authorization
    }
  }, [token, queryClient])

  useEffect(() => {
    const value = token.trim()
    if (!value) return
    const accessToken = {
      token: value,
      expiresAt: new Date(Date.now() + 30 * 60_000).toISOString(),
    }
    startStomp({ getToken: () => accessToken, refresh: NO_REFRESH })
    return () => stopStomp()
  }, [token])

  return (
    <main style={{ padding: 24, maxWidth: 640 }}>
      <h1>캘린더 개발 화면</h1>
      <p>
        로그인 API(<code>POST /api/auth/login</code>)로 받은 accessToken과 내 섬 번호를 넣고
        캘린더를 엽니다. 섬장 권한과 남의 일정은 다른 계정의 토큰으로 바꿔 넣어 확인합니다.
      </p>
      <p>
        <label>
          accessToken{' '}
          <input
            value={token}
            onChange={(event) => setToken(event.target.value)}
            style={{ width: '100%' }}
          />
        </label>
      </p>
      <p>
        <label>
          섬 번호{' '}
          <input
            value={islandIdText}
            onChange={(event) => setIslandIdText(event.target.value)}
            inputMode="numeric"
          />
        </label>
      </p>
      <p style={{ display: 'flex', gap: 8 }}>
        <button type="button" disabled={!ready} onClick={() => setModal({})}>
          캘린더 열기
        </button>
        <button
          type="button"
          disabled={!ready}
          onClick={() => setModal({ newScheduleTitle: '내일 저녁 7시 친구들이랑 저녁' })}
        >
          AI 실패 때처럼 열기 (제목 채운 새 일정)
        </button>
      </p>
      <p>
        실시간 연결: <code>{stomp.status}</code>
        {stomp.stopReason && <> ({stomp.stopReason})</>}
      </p>
      {ready && (
        <CalendarModal
          open={modal !== null}
          islandId={islandId}
          onClose={() => setModal(null)}
          newScheduleTitle={modal?.newScheduleTitle}
        />
      )}
    </main>
  )
}
