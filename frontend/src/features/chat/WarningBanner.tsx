import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef } from 'react'
import { subscribe, useStompStatus } from '@/shared/ws'
import { chatKeys, useConfirmWarning, useUnconfirmedWarnings } from './queries'
import styles from './WarningBanner.module.css'

/** 나에게만 오는 알림 큐. 초대·섬에서 빠짐 같은 다른 알림도 여기로 온다 (world의 useNotifications가 받는다). */
const NOTIFICATION_QUEUE = '/user/queue/notifications'

/** 알림이 경고인지 (`{ type: "WARNING", warningId, reason }`). 다른 알림은 이 화면이 다루지 않는다. */
function isWarningNotification(body: unknown): boolean {
  if (typeof body !== 'object' || body === null) return false
  return (body as Record<string, unknown>).type === 'WARNING'
}

/**
 * 경고 배너 (specs/admin.md "경고"). 로그인한 화면에 하나 붙인다: <WarningBanner />
 *
 * - 아직 확인하지 않은 경고가 있으면 띄우고, [확인]을 눌러야 사라진다. 없으면 아무것도 그리지 않는다.
 * - 확인은 배너를 닫는 것일 뿐 경고가 없어지지 않는다.
 * - 여러 건이면 오래된 것부터 하나씩 보여 준다. 받은 순서대로 읽게 하려고 (서버는 최근 것부터 준다).
 * - 접속 중에 경고를 받으면 알림 큐로 오는 WARNING을 듣고 목록을 다시 불러와 바로 띄운다.
 *   알림의 내용을 그대로 그리지 않고 다시 불러오는 것은, 받은 값을 들고 있지 않으려는 것이다
 *   (CONVENTIONS "WebSocket으로 받은 서버 데이터는 Query 캐시에").
 * - 끊긴 동안 온 알림은 놓치므로, 다시 연결되면 목록을 다시 불러온다.
 * - 누가 신고했는지는 보여 주지 않는다. 서버가 주지 않는다.
 * - 창(dialog)이 아니라서 떠 있는 동안에도 아바타는 움직인다.
 */
export function WarningBanner() {
  const queryClient = useQueryClient()
  const warnings = useUnconfirmedWarnings()
  const confirm = useConfirmWarning()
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

  const items = warnings.data ?? []
  const warning = items.at(-1)
  if (warning === undefined) return null

  return (
    <aside className={styles.banner} role="alert">
      <div className={styles.text}>
        <strong className={styles.title}>
          경고를 받았습니다
          {items.length > 1 && <span className={styles.count}> · 남은 경고 {items.length}건</span>}
        </strong>
        <p className={styles.reason}>{warning.reason}</p>
        <p className={styles.hint}>경고가 쌓이면 이용이 정지될 수 있습니다.</p>
        {confirm.isError && <p className={styles.error}>확인하지 못했습니다. 다시 눌러 주세요</p>}
      </div>
      <button
        type="button"
        className={styles.confirmButton}
        onClick={() => confirm.mutate(warning.id)}
        disabled={confirm.isPending}
      >
        확인
      </button>
    </aside>
  )
}
