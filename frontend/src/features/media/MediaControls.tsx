import { setCamera, setMicrophone, unblockAudio, useMediaStore } from './room'
import styles from './Media.module.css'

/**
 * 마이크·카메라 버튼과 안내. 섬 화면이 원하는 자리에 둔다 (배치는 3D 쪽).
 * 연결되지 않았으면 버튼을 끈다. 안내 문구는 role="status"라 화면 읽기 프로그램도 읽는다.
 */
export function MediaControls() {
  const status = useMediaStore((s) => s.status)
  const notice = useMediaStore((s) => s.notice)
  const micOn = useMediaStore((s) => s.micOn)
  const cameraOn = useMediaStore((s) => s.cameraOn)
  const audioBlocked = useMediaStore((s) => s.audioBlocked)
  const ready = status === 'connected'
  const message = notice ?? (status === 'connecting' ? '음성·화상 연결 중…' : '')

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
      <p className={styles.notice} role="status">
        {message}
      </p>
    </div>
  )
}
