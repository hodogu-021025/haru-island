import { useEffect, useMemo, useRef, useState } from 'react'
import { apiClient } from '@/shared/api'
import { publish, startStomp, stopStomp, subscribe, useStompStatus } from '@/shared/ws'
import { CameraButton, MicButton } from './DeviceButtons'
import { MediaControls } from './MediaControls'
import type { GroundPoint, ProximityDecision } from './proximity'
import { PROXIMITY_INTERVAL_MS, updateProximity, useMediaStore } from './room'
import { useIslandMedia } from './useIslandMedia'
import { VideoGrid } from './VideoGrid'

/** 재발급 API를 쓰지 않아서 개발 화면에서는 재발급이 늘 실패(401)한 것으로 둔다. */
const NO_REFRESH = () => Promise.resolve(null)

/** 개발 화면이 보내는 이동의 seq. world/sync처럼 페이지를 연 시각에서 시작해, 새로고침해도 앞의 값보다 커진다. */
let seq = Date.now()

/** 액세스 토큰의 sub(회원 번호). 개발 화면에서 스냅샷·이동 중 나를 빼는 데만 쓴다. 섬 화면은 world/sync가 나를 넣지 않는다. */
function userIdOf(token: string): number | null {
  try {
    const payload = JSON.parse(atob(token.split('.')[1] ?? '')) as { sub?: unknown }
    return typeof payload.sub === 'string' ? Number(payload.sub) : null
  } catch {
    return null
  }
}

type Point = GroundPoint & { userId: number }

/** 개발 화면에서만 쓰는 느슨한 읽기. 섬 화면은 world/sync가 검사한 값을 쓴다. */
function toPoint(value: unknown): Point | null {
  if (typeof value !== 'object' || value === null) return null
  const { userId, x, z } = value as Record<string, unknown>
  if (typeof userId !== 'number' || typeof x !== 'number' || typeof z !== 'number') return null
  return { userId, x, z }
}

/**
 * 개발용 화면 (http://localhost:5173/dev/media). 3D에 붙기 전까지 음성·화상을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 *
 * 브라우저 두 개(일반 창과 시크릿 창)에서 다른 계정으로 같은 섬에 들어가, 내 위치를 슬라이더로 옮기며
 * 5m 안에서 들리기 시작하고 6m 밖에서 끊기는지, 거리에 따라 소리가 줄어드는지 본다.
 */
export function DevPage() {
  const [token, setToken] = useState('')
  const [islandInput, setIslandInput] = useState('')
  const [enteredIsland, setEnteredIsland] = useState<number | null>(null)
  const [me, setMe] = useState<GroundPoint>({ x: 0, z: 0 })
  const [myUserId, setMyUserId] = useState<number | null>(null)
  const [allUsers, setAllUsers] = useState<ReadonlyMap<number, GroundPoint>>(new Map())
  const others = useMemo(
    () => new Map([...allUsers].filter(([userId]) => userId !== myUserId)),
    [allUsers, myUserId],
  )
  const [decision, setDecision] = useState<ProximityDecision | null>(null)
  const { status: stompStatus, stopReason } = useStompStatus()
  const mediaStatus = useMediaStore((s) => s.status)

  useIslandMedia(enteredIsland)

  const connect = () => {
    const value = token.trim()
    setMyUserId(userIdOf(value))
    apiClient.defaults.headers.common.Authorization = `Bearer ${value}`
    const accessToken = {
      token: value,
      expiresAt: new Date(Date.now() + 30 * 60_000).toISOString(),
    }
    startStomp({ getToken: () => (value ? accessToken : null), refresh: NO_REFRESH })
  }

  const disconnect = () => {
    setEnteredIsland(null)
    stopStomp()
    delete apiClient.defaults.headers.common.Authorization
  }

  // 섬에 들어가기: 스냅샷을 받아야 서버가 그 섬에 있는 것으로 보고 음성·화상 토큰을 준다.
  const [entering, setEntering] = useState<number | null>(null)
  useEffect(() => {
    if (entering === null || stompStatus !== 'connected') return
    const offs = [
      subscribe('/user/queue/island/snapshot', (body) => {
        const snapshot = body as { islandId?: unknown; users?: unknown }
        if (snapshot.islandId !== entering || !Array.isArray(snapshot.users)) return
        const next = new Map<number, GroundPoint>()
        for (const user of snapshot.users as { userId: number; pose: unknown }[]) {
          const point = toPoint({ userId: user.userId, ...(user.pose as object) })
          next.set(user.userId, point ?? { x: 0, z: 0 })
        }
        setAllUsers(next)
        setEnteredIsland(entering)
      }),
      subscribe(`/topic/island/${entering}/presence`, (body) => {
        const message = body as { type?: string; userId?: number }
        const userId = message.userId
        if (typeof userId !== 'number') return
        setAllUsers((before) => {
          const next = new Map(before)
          if (message.type === 'JOIN') next.set(userId, { x: 0, z: 0 })
          if (message.type === 'LEAVE') next.delete(userId)
          return next
        })
      }),
      subscribe(`/topic/island/${entering}/move`, (body) => {
        const point = toPoint(body)
        if (point) setAllUsers((before) => new Map(before).set(point.userId, point))
      }),
    ]
    publish(`/app/island/${entering}/enter`, {})
    return () => offs.forEach((off) => off())
  }, [entering, stompStatus])

  // 내 위치를 보낸다. 다른 브라우저의 개발 화면이 이 좌표로 거리를 잰다. 서버는 나도 다른 사람 목록에 넣지 않는다.
  useEffect(() => {
    if (enteredIsland === null) return
    seq += 1
    publish(`/app/island/${enteredIsland}/move`, {
      seq,
      x: me.x,
      z: me.z,
      rotY: 0,
      animState: 'IDLE',
    })
  }, [enteredIsland, me])

  // 섬 화면에서는 3D 쪽이 0.3초마다 updateProximity를 부른다. 여기서는 타이머로 대신한다.
  const latest = useRef({ me, others })
  useEffect(() => {
    latest.current = { me, others }
  }, [me, others])
  useEffect(() => {
    if (enteredIsland === null) return
    const timer = window.setInterval(() => {
      setDecision(updateProximity(latest.current.me, latest.current.others))
    }, PROXIMITY_INTERVAL_MS)
    return () => window.clearInterval(timer)
  }, [enteredIsland])

  const enter = () => {
    const id = Number(islandInput)
    if (!Number.isInteger(id) || id <= 0) return
    setEnteredIsland(null)
    setAllUsers(new Map())
    setEntering(id)
  }

  return (
    <main>
      <h1>음성·화상 개발 화면 (근접 음성·프라이빗 존)</h1>

      <section>
        <h2>1. 실시간 연결 (STOMP)</h2>
        <p>
          로그인 API(<code>POST /api/auth/login</code>)로 받은 accessToken을 넣고 연결합니다. 토큰
          요청(REST)에도 같은 토큰을 씁니다.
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
          disabled={!token.trim() || (stompStatus !== 'idle' && stompStatus !== 'stopped')}
        >
          연결
        </button>{' '}
        <button type="button" onClick={disconnect} disabled={stompStatus === 'idle'}>
          끊기
        </button>
        <p>
          상태: {stompStatus}
          {stopReason ? ` / ${stopReason}` : ''}
        </p>
      </section>

      <section>
        <h2>2. 섬 들어가기</h2>
        <input
          value={islandInput}
          onChange={(event) => setIslandInput(event.target.value)}
          placeholder="섬 번호"
          inputMode="numeric"
          size={8}
        />{' '}
        <button type="button" onClick={enter} disabled={stompStatus !== 'connected'}>
          들어가기
        </button>
        <p>
          섬에서 나가는 메시지는 따로 없습니다. 1의 [끊기]를 누르면 서버가 5초 뒤 퇴장을 확정하고,
          다른 브라우저 화면에서 이 사람이 음성·화상 방에서도 빠집니다 (서버가 방에서 내보냄). 다른
          섬 번호로 들어가면 바로 옮겨 갑니다.
        </p>
        <p>
          들어간 섬: {enteredIsland ?? '-'} / 음성·화상: {mediaStatus}
        </p>
      </section>

      <section>
        <h2>3. 마이크·카메라</h2>
        <MicButton />
        <CameraButton />
        <MediaControls />
        <VideoGrid nameOf={(userId) => `#${userId}`} />
      </section>

      <section>
        <h2>4. 내 위치 (3D 대신)</h2>
        <label>
          x {me.x.toFixed(1)}m{' '}
          <input
            type="range"
            min={-10}
            max={10}
            step={0.5}
            value={me.x}
            onChange={(event) => setMe({ ...me, x: Number(event.target.value) })}
          />
        </label>{' '}
        <label>
          z {me.z.toFixed(1)}m{' '}
          <input
            type="range"
            min={-10}
            max={10}
            step={0.5}
            value={me.z}
            onChange={(event) => setMe({ ...me, z: Number(event.target.value) })}
          />
        </label>
        <table>
          <thead>
            <tr>
              <th>사람</th>
              <th>위치</th>
              <th>거리</th>
              <th>소리</th>
              <th>볼륨</th>
              <th>영상</th>
            </tr>
          </thead>
          <tbody>
            {[...others].map(([userId, point]) => (
              <tr key={userId}>
                <td>#{userId}</td>
                <td>
                  ({point.x.toFixed(1)}, {point.z.toFixed(1)})
                </td>
                <td>{Math.hypot(point.x - me.x, point.z - me.z).toFixed(1)}m</td>
                <td>{decision?.hearing.has(userId) ? '듣는 중' : '-'}</td>
                <td>{decision?.volumes.get(userId)?.toFixed(2) ?? '-'}</td>
                <td>{decision?.videos.includes(userId) ? '받음' : '-'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>
    </main>
  )
}
