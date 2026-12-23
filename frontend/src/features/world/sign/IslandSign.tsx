import '@fontsource/dongle/700.css'
import { useLayoutEffect, useRef, useState } from 'react'
import { useInputStore } from '../input/inputStore'
import styles from './IslandSign.module.css'
import { SignArt } from './SignArt'

/** 명패의 글자 크기(1em)가 그림 좌표에서 차지하는 값. 글자 크기를 바꾸면 그림도 같은 비율로 커진다. */
const EM_UNITS = 20

/**
 * 지금 있는 섬을 알려 주는 명패: 화면 위에서 내려온 덩굴 두 가닥에 통나무 판이 매달려 있고 섬 이름이 적혀 있다.
 *
 * 섬 이름이 길면 판도 옆으로 늘어난다 (모서리와 잎은 늘어나지 않음). 자리가 모자라면 이름을 줄임표로 줄인다.
 * 걷는 동안에는 덩굴째 화면 위로 올라가 보이지 않고, 멈추면 다시 내려온다. 화면 밖으로 옮기기만 하므로 화면 낭독기는 멈출 때마다
 * 다시 읽지 않는다. [메뉴]가 펼쳐진 동안에도 겹치지 않게 올라가 있다 (IslandSign.module.css).
 * 누를 것이 없어 누르기를 막지 않는다. 섬을 옮기면 화면 낭독기가 "ㅇㅇㅇ의 섬에 있어요"라고 읽는다.
 *
 * 화면 위 가운데에 놓는 것과 좁은 화면에서 작아지는 것은 IslandSign.module.css가, 왼쪽 위 안내들이 비켜 주는 것은
 * WorldPage.module.css의 `[data-island-sign]` 규칙이 한다.
 */
export function IslandSign({ name }: { name: string }) {
  const ref = useRef<HTMLParagraphElement>(null)
  const walking = useInputStore(({ moveInput }) => moveInput.x !== 0 || moveInput.y !== 0)
  // 그림 좌표로 잰 판의 너비. 0이면 아직 재지 않은 것이다.
  const [width, setWidth] = useState(0)

  useLayoutEffect(() => {
    const sign = ref.current
    if (!sign) return
    const measure = () => {
      const fontSize = parseFloat(getComputedStyle(sign).fontSize)
      setWidth(Math.round((sign.offsetWidth / fontSize) * EM_UNITS))
    }
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(sign)
    return () => observer.disconnect()
  }, [])

  return (
    <p
      ref={ref}
      className={walking ? `${styles.sign} ${styles.raised}` : styles.sign}
      aria-live="polite"
      data-island-sign
    >
      {width > 0 && (
        <svg
          className={styles.art}
          viewBox={`0 0 ${width} 110`}
          aria-hidden="true"
          focusable="false"
        >
          <SignArt width={width} />
        </svg>
      )}
      <span className={styles.name}>{name}</span>
      <span className={styles.srOnly}>에 있어요</span>
    </p>
  )
}
