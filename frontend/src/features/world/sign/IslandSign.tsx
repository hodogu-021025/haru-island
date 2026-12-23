import { useLayoutEffect, useRef, useState } from 'react'
import styles from './IslandSign.module.css'
import { SIGN_ART, type SignDesign } from './signArt'

/** 명패 글자의 크기가 그림 좌표에서 차지하는 값. 글자 크기를 바꾸면 그림도 같은 비율로 커진다. */
const FONT_UNITS = 20

/**
 * 지금 있는 섬을 알려 주는 명패: 화면 위에서 내려온 덩굴 두 가닥에 나무판이 매달려 있고 "ㅇㅇㅇ의 섬에 있어요"가 적혀 있다.
 *
 * 섬 이름이 길면 판도 옆으로 늘어난다 (모서리와 잎은 늘어나지 않음). 자리가 모자라면 이름만 줄임표로 줄인다.
 * 누를 것이 없어 누르기를 막지 않는다. 섬을 옮기면 바뀐 이름을 화면 낭독기가 읽는다.
 *
 * 화면 위 가운데에 놓는 것과 좁은 화면에서 작아지는 것은 IslandSign.module.css가, 왼쪽 위 안내들이 비켜 주는 것은
 * WorldPage.module.css의 `[data-island-sign]` 규칙이 한다.
 */
export function IslandSign({ name, design = 'log' }: { name: string; design?: SignDesign }) {
  const ref = useRef<HTMLParagraphElement>(null)
  // 그림 좌표로 잰 판의 너비. 0이면 아직 재지 않은 것이다.
  const [width, setWidth] = useState(0)

  useLayoutEffect(() => {
    const sign = ref.current
    if (!sign) return
    const measure = () => {
      const fontSize = parseFloat(getComputedStyle(sign).fontSize)
      setWidth(Math.round((sign.offsetWidth / fontSize) * FONT_UNITS))
    }
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(sign)
    return () => observer.disconnect()
  }, [])

  const Art = SIGN_ART[design]
  return (
    <p
      ref={ref}
      className={`${styles.sign} ${design === 'plank' ? styles.carved : ''}`}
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
          <Art width={width} />
        </svg>
      )}
      <span className={styles.name}>{name}</span>
      <span className={styles.rest}>에 있어요</span>
    </p>
  )
}
