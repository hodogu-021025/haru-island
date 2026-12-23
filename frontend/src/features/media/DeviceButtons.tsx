import { useEffect, type ReactNode } from 'react'
import { HaruLoader } from '@/shared/ui'
import { useStompStatus } from '@/shared/ws'
import {
  type OutReason,
  releaseCamera,
  retryIslandMedia,
  setCamera,
  setMicrophone,
  useMediaStore,
} from './room'
import { useDevicePermission } from './useDevicePermission'
import styles from './Media.module.css'

const ASK_TEXT = '권한 허용을 해주세요!'

/** 버튼마다 자기가 못 쓰는 것만 알린다. 두 낱말 모두 받침으로 끝나 조사가 같다. */
type MediaWord = '음성' | '화상'

function outText(reason: OutReason, word: MediaWord): string {
  switch (reason) {
    case 'unavailable':
      return `${word}을 쓸 수 없어요`
    case 'notMember':
      return `이 섬의 ${word}에 들어갈 수 없어요`
    case 'islandLost':
      return `섬 연결이 끊겨 ${word}을 껐어요`
    case 'removed':
      return `섬에서 나가 ${word}이 끊겼어요`
    case 'disconnected':
      return `${word} 연결이 끊겼어요`
  }
}

/** 마이크를 켜고 끄는 아이콘 버튼. 음성을 못 쓰면 왼쪽의 패널이 알린다. */
export function MicButton() {
  const on = useMediaStore((s) => s.micOn)
  return (
    <LinkPanel word="음성">
      <DeviceButton device="microphone" name="마이크" on={on} onToggle={setMicrophone}>
        <rect x="9" y="3.5" width="6" height="11" rx="3" />
        <path d="M5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3M9 21h6" />
      </DeviceButton>
    </LinkPanel>
  )
}

/**
 * 카메라를 켜고 끄는 아이콘 버튼. 화상을 못 쓰면 버튼 곁의 안내(LinkPanel)가 알린다. 섬 화면은 회의 중에만 띄운다. 버튼이 사라지면 카메라도 끈다
 * (끌 버튼 없이 켜져 있지 않게).
 */
export function CameraButton() {
  const on = useMediaStore((s) => s.cameraOn)
  useEffect(() => () => void releaseCamera(), [])
  return (
    <LinkPanel word="화상">
      <DeviceButton device="camera" name="카메라" on={on} onToggle={setCamera}>
        <rect x="3" y="6.5" width="12.5" height="11" rx="2.5" />
        <path d="m15.5 11 5.5-3v8l-5.5-3" />
      </DeviceButton>
    </LinkPanel>
  )
}

/**
 * 버튼 곁에 안내(.note)를 붙인다. 기본은 버튼 왼쪽으로 늘어난 알약이고, 섬 화면이 자리에 따라 버튼 아래 말풍선으로 바꾼다. 음성·화상에 들어가지 못했거나 끊겼으면 노란 바탕에 까닭과 [다시 연결]을, 들어가는 중이면 연결 중 표시를
 * 보여 준다. 음성과 화상은 한 방이라 어느 쪽의 [다시 연결]을 눌러도 둘 다 다시 잇는다.
 * 섬 연결(STOMP)이 끊겨 있으면 눌러도 들어갈 수 없으므로 감춘다: 그동안은 섬 화면의 연결 안내가 같은 일을 알리고, 연결이 돌아오면 보인다.
 */
function LinkPanel({ word, children }: { word: MediaWord; children: ReactNode }) {
  const connecting = useMediaStore((s) => s.status === 'connecting')
  const outReason = useMediaStore((s) => s.outReason)
  const stompConnected = useStompStatus((s) => s.status === 'connected')
  const out = stompConnected ? outReason : null
  const look = out ? `${styles.note} ${styles.noteOut}` : connecting ? styles.note : undefined

  return (
    <div
      className={styles.link}
      // 섬 화면이 늘어난 패널과 겹치는 것을 비키는 데 쓴다 (WorldPage.module.css).
      data-media-panel={out || connecting ? word : undefined}
    >
      <div className={look}>
        {/* 낭독기는 이 줄(role="status")이 바뀔 때 읽으므로 비어 있어도 붙여 둔다. 연결 중 표시(inline)는 label이 이 줄로 읽힌다. */}
        <p className={styles.linkText} role="status">
          {connecting ? (
            <HaruLoader size="inline" label={`${word} 연결 중`} />
          ) : (
            out && outText(out, word)
          )}
        </p>
        {out && (
          <button
            type="button"
            className={styles.retry}
            // 좁은 화면에서는 까닭 글자를 접으므로 버튼이 까닭도 함께 알린다.
            aria-label={`${outText(out, word)}. 음성·화상 다시 연결`}
            title={`${outText(out, word)}. 다시 연결`}
            onClick={retryIslandMedia}
          >
            <RetryIcon />
          </button>
        )}
      </div>
      {children}
    </div>
  )
}

/**
 * 마이크·카메라 버튼: 동그라미 아이콘 하나. 섬 화면이 원하는 자리에 둔다 (배치는 3D 쪽).
 *
 * - 켜져 있으면 초록색, 꺼져 있으면 빨간색에 빗금이 그어진 아이콘이다. 색만으로 구분하지 않게 모양도 바꾼다.
 * - 브라우저가 허용하지 않았으면(아직 묻지 않았거나 막음) 버튼 곁의 안내(.note)로 "권한 허용을 해주세요!"를 보여 준다. 안내를
 *   눌러도 켠다: 아직 묻지 않았으면 이때 브라우저가 권한을 묻는다.
 * - 음성·화상에 연결되지 않았으면 끄고, 권한 안내도 하지 않는다 (허용해도 켤 수 없다). 그 까닭은 LinkPanel이 알린다.
 *
 * @param children 아이콘의 선 (24 × 24)
 */
function DeviceButton({
  device,
  name,
  on,
  onToggle,
  children,
}: {
  device: 'microphone' | 'camera'
  name: string
  on: boolean
  onToggle: (on: boolean) => Promise<void>
  children: ReactNode
}) {
  const ready = useMediaStore((s) => s.status === 'connected')
  const blocked = useMediaStore((s) => s.blocked[device])
  const allowed = useMediaStore((s) => s.allowed[device])
  const permission = useDevicePermission(device)
  const asking =
    ready && !on && (blocked || permission === 'denied' || (permission === 'prompt' && !allowed))
  const label = `${name} ${on ? '끄기' : '켜기'}`

  return (
    <button
      type="button"
      className={styles.device}
      // 섬 화면이 늘어난 버튼과 겹치는 회의 캘린더와 참석자 칸을 비키는 데 쓴다 (WorldPage.module.css).
      data-asking={asking ? device : undefined}
      aria-label={asking ? `${label}. ${ASK_TEXT}` : label}
      disabled={!ready}
      onClick={() => void onToggle(!on)}
    >
      {asking && <span className={`${styles.note} ${styles.noteAsk}`}>{ASK_TEXT}</span>}
      <span className={on ? `${styles.deviceCircle} ${styles.deviceOn}` : styles.deviceCircle}>
        <svg
          viewBox="0 0 24 24"
          width={24}
          height={24}
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          aria-hidden="true"
          focusable="false"
        >
          {children}
          {!on && (
            <>
              {/* 빗금 둘레를 바탕색으로 지워, 겹친 아이콘 선과 빗금이 붙어 보이지 않게 한다. */}
              <path d="M19 3.5 5 20.5" className={styles.deviceSlashGap} />
              <path d="M19 3.5 5 20.5" strokeWidth={2} />
            </>
          )}
        </svg>
      </span>
    </button>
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
