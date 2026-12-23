import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef } from 'react'
import { subscribe, useStompStatus } from '@/shared/ws'
import { chatKeys, useUnconfirmedWarnings } from './queries'
import styles from './WarningBanner.module.css'

/** 나에게만 오는 알림 큐. 초대·섬에서 빠짐 같은 다른 알림도 여기로 온다 (world의 useNotifications가 받는다). */
const NOTIFICATION_QUEUE = '/user/queue/notifications'

/** 알림이 경고인지 (`{ type: "WARNING", warningId, reason }`). 다른 알림은 이 화면이 다루지 않는다. */
function isWarningNotification(body: unknown): boolean {
  if (typeof body !== 'object' || body === null) return false
  return (body as Record<string, unknown>).type === 'WARNING'
}

/**
 * 경고 배너 (specs/admin.md "경고"). 로그인한 화면에 하나 붙인다: <WarningBanner onOpen={받은 경고 창 열기} />
 *
 * - 아직 확인하지 않은 경고가 있으면 받았다는 것만 한 줄로 알린다. 없으면 아무것도 그리지 않는다.
 * - 까닭은 동그란 [?]를 누르면 열리는 "받은 경고" 창(MyWarningsDialog)에서 본다. 창이 보여 준 경고는 확인한 것이 되어 배너가 사라진다.
 * - 접속 중에 경고를 받으면 알림 큐로 오는 WARNING을 듣고 목록을 다시 불러와 바로 띄운다.
 *   알림의 내용을 그대로 그리지 않고 다시 불러오는 것은, 받은 값을 들고 있지 않으려는 것이다
 *   (CONVENTIONS "WebSocket으로 받은 서버 데이터는 Query 캐시에").
 * - 끊긴 동안 온 알림은 놓치므로, 다시 연결되면 목록을 다시 불러온다.
 * - 누가 신고했는지는 보여 주지 않는다. 서버가 주지 않는다.
 * - 창(dialog)이 아니라서 떠 있는 동안에도 아바타는 움직인다.
 *
 * @param onOpen "받은 경고" 창 열기
 */
export function WarningBanner({ onOpen }: { onOpen: () => void }) {
  const queryClient = useQueryClient()
  const warnings = useUnconfirmedWarnings()
  const started = useStompStatus((state) => state.status !== 'idle')
  // 연결된 동안만 값이 있다 (끊기면 0). 연결이 새로 맺어질 때마다 바뀐다.
  const connectionId = useStompStatus((state) =>
    state.status === 'connected' ? state.connectionId : 0,
  )
  // 마지막으로 맺어졌던 연결. 0이면 이 화면에서 아직 연결된 적이 없다.
  const lastConnectionRef = useRef(0)

  useEffect(() => {
    if (!started) return
    return subscribe(NOTIFICATION_QUEUE, (body) => {
      if (!isWarningNotification(body)) return
      void queryClient.invalidateQueries({ queryKey: chatKeys.warnings })
    })
  }, [started, queryClient])

  useEffect(() => {
    if (connectionId === 0) return
    const reconnected =
      lastConnectionRef.current !== 0 && lastConnectionRef.current !== connectionId
    lastConnectionRef.current = connectionId
    if (reconnected) void queryClient.invalidateQueries({ queryKey: chatKeys.warnings })
  }, [connectionId, queryClient])

  const count = warnings.data?.length ?? 0
  if (count === 0) return null

  return (
    <aside className={styles.banner} role="alert">
      <strong className={styles.title}>
        관리자에게 경고를 받았습니다{count > 1 && ` (${count}건)`}
      </strong>
      <button
        type="button"
        className={styles.openButton}
        aria-label="경고 받은 까닭 보기"
        title="까닭 보기"
        onClick={onOpen}
      >
        ?
      </button>
    </aside>
  )
}
