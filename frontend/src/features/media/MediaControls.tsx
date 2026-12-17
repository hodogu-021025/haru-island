import { HaruLoader } from '@/shared/ui'
import { useStompStatus } from '@/shared/ws'
import { retryIslandMedia, setCamera, setMicrophone, unblockAudio, useMediaStore } from './room'
import styles from './Media.module.css'

/**
 * 마이크·카메라 버튼과 안내. 섬 화면이 원하는 자리에 둔다 (배치는 3D 쪽).
 * 연결되지 않았으면 버튼을 끈다. 안내 문구는 role="status"라 화면 읽기 프로그램도 읽는다.
 * 들어가지 못했거나 끊겼으면 [다시 연결]을 보여 준다. 섬 연결(STOMP)이 아직 끊겨 있으면 눌러도 들어갈 수 없어 꺼 둔다.
 */
export function MediaControls() {
  const status = useMediaStore((s) => s.status)
  const notice = useMediaStore((s) => s.notice)
  const micOn = useMediaStore((s) => s.micOn)
  const cameraOn = useMediaStore((s) => s.cameraOn)
  const audioBlocked = useMediaStore((s) => s.audioBlocked)
  const ready = status === 'connected'
  const canRetry = status === 'unavailable' || status === 'disconnected'
  const stompConnected = useStompStatus((s) => s.status === 'connected')

  return (
    <div className={styles.controls}>
      <button
        type="button"
        aria-pressed={micOn}
        disabled={!ready}
        onClick={() => void setMicrophone(!micOn)}
      >
        {micOn ? '마이크 끄기' : '마이크 켜기'}
      </button>
      <button
        type="button"
        aria-pressed={cameraOn}
        disabled={!ready}
        onClick={() => void setCamera(!cameraOn)}
      >
        {cameraOn ? '카메라 끄기' : '카메라 켜기'}
      </button>
      {ready && audioBlocked && (
        <button type="button" onClick={() => void unblockAudio()}>
          소리 켜기
        </button>
      )}
      {canRetry && (
        <button type="button" disabled={!stompConnected} onClick={retryIslandMedia}>
          다시 연결
        </button>
      )}
      {/* 낭독기는 이 줄(role="status")이 바뀔 때 읽는다. 연결 중 표시(inline)는 따로 알리지 않아서 label이 이 줄로 읽힌다. */}
      <p className={styles.notice} role="status">
        {status === 'connecting' ? <HaruLoader size="inline" label="음성·화상 연결 중" /> : notice}
      </p>
    </div>
  )
}
