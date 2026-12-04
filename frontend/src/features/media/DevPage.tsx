import { useState } from 'react'
import { startStomp, stopStomp, useStompStatus } from '@/shared/ws'

/** 재발급 API가 아직 없어서 개발 화면에서는 재발급이 늘 실패(401)한 것으로 둔다. */
const NO_REFRESH = () => Promise.resolve(null)

/**
 * 개발용 화면 (http://localhost:5173/dev/media). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 *
 * 지금은 실시간 연결(STOMP)을 직접 붙여 보는 칸만 있다. 로그인 API로 받은 accessToken을 넣으면 그 토큰으로 연결한다.
 */
export function DevPage() {
  const [token, setToken] = useState('')
  const { status, stopReason, notice } = useStompStatus()

  const connect = () => {
    const accessToken = { token, expiresAt: new Date(Date.now() + 30 * 60_000).toISOString() }
    startStomp({ getToken: () => (token ? accessToken : null), refresh: NO_REFRESH })
  }

  return (
    <main>
      <h1>음성·화상 개발 화면 (근접 음성·프라이빗 존)</h1>

      <section>
        <h2>실시간 연결 (STOMP)</h2>
        <p>
          로그인 API(<code>POST /api/auth/login</code>)로 받은 accessToken을 넣고 연결합니다. 아무
          값이나 넣으면 서버가 거부해서 <code>stopped / LOGIN_REQUIRED</code>가 됩니다.
        </p>
        <input
          value={token}
          onChange={(event) => setToken(event.target.value)}
          placeholder="Access Token"
          size={60}
        />{' '}
        <button
          type="button"
          onClick={connect}
          disabled={status !== 'idle' && status !== 'stopped'}
        >
          연결
        </button>{' '}
        <button type="button" onClick={stopStomp} disabled={status === 'idle'}>
          끊기
        </button>
        <dl>
          <dt>상태</dt>
          <dd>{status}</dd>
          <dt>멈춘 이유</dt>
          <dd>{stopReason ?? '-'}</dd>
          <dt>알림</dt>
          <dd>{notice ?? '-'}</dd>
        </dl>
      </section>
    </main>
  )
}
