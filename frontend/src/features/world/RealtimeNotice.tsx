import { reconnectRealtime, useRealtimeChecking } from '@/features/auth'
import { useStompStatus } from '@/shared/ws'
import styles from './WorldPage.module.css'

/**
 * 섬 화면 오른쪽 위의 실시간 연결 안내 (specs/auth.md "실시간 연결", specs/world.md 연결 종료 사유 코드).
 *
 * 연결된 동안과 처음 연결하는 동안은 아무것도 보이지 않는다. 로그인이 끝나서 끊긴 경우(다른 기기 로그인, 정지 등)는 로그인 화면으로 가므로
 * 여기서 다루지 않는다 (features/auth의 watchRealtimeSession).
 */
export function RealtimeNotice() {
  const status = useStompStatus((state) => state.status)
  const stopReason = useStompStatus((state) => state.stopReason)
  const checking = useRealtimeChecking()

  if (status === 'reconnecting' || (status === 'stopped' && checking)) {
    return (
      <p className={styles.realtime} role="status">
        다시 연결하는 중…
      </p>
    )
  }
  if (status !== 'stopped' || stopReason === 'OTHER_DEVICE_LOGIN') return null

  if (stopReason === 'FORCE_DISCONNECTED') {
    // 명세대로 저절로 다시 잇지 않는다. 새로고침하면 다시 들어올 수 있다.
    return (
      <div className={styles.realtimeStopped} role="alert">
        <p className={styles.realtimeText}>
          관리자에 의해 접속이 종료되었습니다. 새로고침하면 다시 들어올 수 있어요.
        </p>
        <button
          type="button"
          className={styles.realtimeButton}
          onClick={() => window.location.reload()}
        >
          새로고침
        </button>
      </div>
    )
  }

  const replaced = stopReason === 'REPLACED'
  return (
    <div className={styles.realtimeStopped} role="alert">
      <p className={styles.realtimeText}>
        {replaced
          ? '다른 탭에서 섬을 열었어요. 실시간 연결은 한 탭에서만 쓸 수 있어요.'
          : '실시간 연결이 끊겼어요.'}
      </p>
      <button type="button" className={styles.realtimeButton} onClick={reconnectRealtime}>
        {replaced ? '이 탭에서 계속하기' : '다시 연결'}
      </button>
    </div>
  )
}
