import { HaruLoader } from '@/shared/ui'
import { useStompStatus } from '@/shared/ws'
import { retryIslandMedia, unblockAudio, useMediaStore } from './room'
import styles from './Media.module.css'

/**
 * 음성·화상 안내와 [다시 연결]·[소리 켜기]. 섬 화면이 원하는 자리에 둔다 (배치는 3D 쪽). 마이크·카메라는 아이콘 버튼으로 따로 둔다
 * (DeviceButtons). 알릴 것이 없으면 아무것도 보이지 않는다. 안내 문구는 role="status"라 화면 읽기 프로그램도 읽는다.
 * 들어가지 못했거나 끊겼으면 안내 오른쪽에 [다시 연결](도는 화살표 아이콘)을 보여 준다. 섬 연결(STOMP)이 아직 끊겨 있으면 눌러도 들어갈 수 없으므로 안내까지
 * 감춘다: 그동안은 섬 화면의 연결 안내가 같은 일을 알리고, 연결이 돌아오면 보인다.
 */
export function MediaControls() {
  const status = useMediaStore((s) => s.status)
  const notice = useMediaStore((s) => s.notice)
  const audioBlocked = useMediaStore((s) => s.audioBlocked)
  const ready = status === 'connected'
  const out = status === 'unavailable' || status === 'disconnected'
  const stompConnected = useStompStatus((s) => s.status === 'connected')
  const canRetry = out && stompConnected

  return (
    <div className={styles.controls}>
      {ready && audioBlocked && (
        <button type="button" onClick={() => void unblockAudio()}>
          소리 켜기
        </button>
      )}
      {/* 낭독기는 이 줄(role="status")이 바뀔 때 읽는다. 연결 중 표시(inline)는 따로 알리지 않아서 label이 이 줄로 읽힌다. */}
      <p className={styles.notice} role="status">
        {status === 'connecting' ? (
          <HaruLoader size="inline" label="음성·화상 연결 중" />
        ) : (
          (!out || stompConnected) && notice
        )}
      </p>
      {canRetry && (
        <button
          type="button"
          className={styles.retry}
          aria-label="다시 연결"
          title="다시 연결"
          onClick={retryIslandMedia}
        >
          <RetryIcon />
        </button>
      )}
    </div>
  )
}

/** 시계 방향으로 도는 화살표 */
function RetryIcon() {
  return (
    <svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true">
      <path
        d="M16.8 17.7A7.5 7.5 0 1 1 18.7 8.6"
        fill="none"
        stroke="currentColor"
        strokeWidth="2.4"
        strokeLinecap="round"
      />
      <path
        d="M15.8 9h6.2l-3.1 4z"
        fill="currentColor"
        stroke="currentColor"
        strokeWidth="1.4"
        strokeLinejoin="round"
      />
    </svg>
  )
}
