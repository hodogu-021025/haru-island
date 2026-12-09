import { useCallback, useEffect, useRef, useState } from 'react'
import { signOutNow, useMe, useRealtimeConnection } from '@/features/auth'
import { AvatarPicker } from './AvatarPicker'
import { useServerLook } from './avatar/useServerLook'
import { useLookStore, type LookChange } from './avatar/lookStore'
import { useCurrentIsland } from './currentIsland'
import { IslandCalendar } from './IslandCalendar'
import { IslandScene } from './IslandScene'
import { RealtimeNotice } from './RealtimeNotice'
import styles from './WorldPage.module.css'

/**
 * 첫 화면(/): 3D 섬. 화면 전체를 섬이 채우고, 아래에 캐릭터·펫 고르기가 있다. 로그인해야 들어온다 (app/router.tsx).
 *
 * 캐릭터·펫은 서버에 저장한 값(GET /api/me)으로 그리고, 고르면 서버에 저장한다. 내 정보를 받는 동안이나 받지 못했을 때는
 * 이 브라우저(localStorage)에 기억한 값으로 그린다. 내 아바타 머리 위에는 내 닉네임을 띄운다(받기 전에는 띄우지 않음).
 * 들어오면 실시간 연결(STOMP)을 시작하고, 끊기면 오른쪽 위에 안내한다 (RealtimeNotice).
 * 캘린더는 게시판 앞에서 F를 누르거나 오른쪽 위 [캘린더]로 연다 (IslandCalendar).
 * 다른 사람 아바타(실시간 동기화)는 world/sync가 붙으면 그린다.
 */
export function WorldPage() {
  useRealtimeConnection()
  const server = useServerLook(true)
  // useServerLook과 같은 내 정보 캐시를 읽는다 (요청은 한 번).
  const nickname = useMe().data?.nickname ?? null
  const character = useLookStore((state) => state.character)
  const pet = useLookStore((state) => state.pet)
  const changeLocal = useLookStore((state) => state.change)
  const [leaving, setLeaving] = useState(false)
  const [logoutError, setLogoutError] = useState<string | null>(null)
  const island = useCurrentIsland()
  const [calendarOpen, setCalendarOpen] = useState(false)
  const openCalendar = useCallback(() => setCalendarOpen(true), [])
  const closeCalendar = useCallback(() => setCalendarOpen(false), [])

  const look = server.look ?? { character, pet }
  // 내 정보를 받는 동안 고른 것. 받은 뒤 서버에 저장한다: 그냥 두면 받자마자 서버 값으로 되돌아가 고른 것이 사라진다.
  const pendingRef = useRef<LookChange | null>(null)
  // 서버 값이 있으면 서버에 저장하고, 다음에 받는 동안 보일 값도 같게 이 브라우저에 기억한다.
  const change: typeof changeLocal = (next) => {
    changeLocal(next)
    if (server.look) server.change(next)
    else if (server.loading) pendingRef.current = { ...pendingRef.current, ...next }
  }
  const serverReady = server.look !== null
  const saveServerLook = server.change
  useEffect(() => {
    if (!serverReady || !pendingRef.current) return
    saveServerLook(pendingRef.current)
    pendingRef.current = null
  }, [serverReady, saveServerLook])

  const logout = async () => {
    setLeaving(true)
    setLogoutError(null)
    try {
      // 끝나면 로그인 상태가 풀려 RequireAuth가 /login으로 보낸다.
      await signOutNow()
    } catch {
      // 서버가 쿠키를 지우지 못했을 수 있어 로그인 상태를 그대로 둔다 (signOutNow). 다시 누르게 한다.
      setLeaving(false)
      setLogoutError('로그아웃하지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요.')
    }
  }
  const islandError = island.failed
    ? '섬 정보를 불러오지 못해 캘린더를 열 수 없어요. 새로고침해 주세요.'
    : null
  const error = logoutError ?? server.error ?? islandError

  return (
    <main className={styles.page}>
      <IslandScene look={look} nickname={nickname} />
      <AvatarPicker look={look} onChange={change} />
      <div className={styles.corner}>
        <div className={styles.topBar}>
          <p className={styles.hint}>WASD 또는 방향키로 이동</p>
          <button
            type="button"
            className={styles.topButton}
            onClick={openCalendar}
            disabled={island.islandId === null}
          >
            캘린더
          </button>
          <button
            type="button"
            className={styles.topButton}
            onClick={() => void logout()}
            disabled={leaving}
          >
            {leaving ? '로그아웃 중…' : '로그아웃'}
          </button>
        </div>
        <RealtimeNotice />
        {error && (
          <p className={styles.error} role="alert">
            {error}
          </p>
        )}
      </div>
      <IslandCalendar
        open={calendarOpen}
        islandId={island.islandId}
        onOpen={openCalendar}
        onClose={closeCalendar}
      />
    </main>
  )
}
