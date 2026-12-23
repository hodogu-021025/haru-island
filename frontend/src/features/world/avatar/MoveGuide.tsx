import { Html } from '@react-three/drei'
import { useThree } from '@react-three/fiber'
import type { CSSProperties } from 'react'
import { CAMERA_OFFSET } from '../camera/cameraOffset'
import styles from './MoveGuide.module.css'
import { useFadeOut } from './useFadeOut'

/** 말풍선(SpeechBubble)과 같이 장면과 같은 층에 두어, 화면 버튼과 창 아래에 그린다. */
const Z_INDEX_RANGE: [number, number] = [0, 0]

/** 사라질 때 흐려지는 시간 (ms). MoveGuide.module.css의 .leaving 애니메이션 길이와 같다. */
const FADE_OUT_MS = 300

/** 카메라에서 아바타까지의 거리 (m). 따라가는 동안에는 늘 같다. */
const CAMERA_DISTANCE = Math.hypot(CAMERA_OFFSET.x, CAMERA_OFFSET.y, CAMERA_OFFSET.z)

const ARROWS = [styles.up, styles.right, styles.down, styles.left]

/**
 * 내 아바타 둘레의 이동 안내 (specs/world.md "조작 안내"): 상하좌우의 반투명한 흰 화살표가 바깥쪽으로 천천히 오가고, 그 아래에
 * "WASD 또는 방향키로 이동"이 뜬다. 언제 띄울지는 부르는 쪽(guideStore의 useMoveGuide)이 정한다.
 *
 * 카메라가 고정된 각도로 내려다보므로 화면의 위아래가 곧 걷는 방향이다. 아바타의 크기는 화면 높이를 따라 달라져서, 화살표의 자리와
 * 크기도 아바타 자리의 1m가 화면에서 몇 px인지(--meter)로 정한다. 글자는 읽을 수 있게 늘 같은 크기다.
 * 누르기를 막지 않는다.
 */
export function MoveGuide({ show }: { show: boolean }) {
  const { shown, leaving } = useFadeOut(show || null, FADE_OUT_MS)
  const meter = useThree(({ camera, size }) => {
    const fov = 'fov' in camera && typeof camera.fov === 'number' ? camera.fov : 45
    return size.height / (2 * CAMERA_DISTANCE * Math.tan((fov * Math.PI) / 360))
  })
  if (shown === null) return null

  return (
    <Html zIndexRange={Z_INDEX_RANGE} pointerEvents="none">
      <div
        className={leaving ? `${styles.guide} ${styles.leaving}` : styles.guide}
        style={{ '--meter': `${meter}px` } as CSSProperties}
      >
        {ARROWS.map((direction) => (
          <span key={direction} className={`${styles.arrow} ${direction}`} aria-hidden="true">
            <svg viewBox="0 0 24 24" focusable="false">
              <path d="M12 6 20 18H4Z" />
            </svg>
          </span>
        ))}
        <p className={styles.text}>WASD 또는 방향키로 이동</p>
      </div>
    </Html>
  )
}
