import { unblockAudio, useMediaStore } from './room'
import styles from './Media.module.css'

/**
 * 음성·화상을 쓰는 동안의 안내(마이크·카메라의 권한과 장치)와 [소리 켜기]. 섬 화면이 원하는 자리에 둔다 (배치는 3D 쪽). 알릴 것이 없으면
 * 아무것도 보이지 않는다. 안내 문구는 role="status"라 화면 읽기 프로그램도 읽는다.
 * 들어가지 못했거나 끊긴 것은 마이크 버튼 옆의 패널이 알린다 (DeviceButtons의 MicButton).
 */
export function MediaControls() {
  const ready = useMediaStore((s) => s.status === 'connected')
  const notice = useMediaStore((s) => s.notice)
  const audioBlocked = useMediaStore((s) => s.audioBlocked)

  return (
    <div className={styles.controls}>
      {ready && audioBlocked && (
        <button type="button" onClick={() => void unblockAudio()}>
          소리 켜기
        </button>
      )}
      <p className={styles.notice} role="status">
        {ready && notice}
      </p>
    </div>
  )
}
