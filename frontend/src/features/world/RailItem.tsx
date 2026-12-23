import type { ReactNode } from 'react'
import styles from './WorldPage.module.css'

/**
 * 섬 화면 오른쪽 위 버튼 줄(과 오른쪽 아래 AI 섬지기)의 한 칸: 동그라미 버튼(styles.railButton)과, 마우스를 올리거나 키보드로 초점을 주면 버튼 아래(AI 섬지기는 위)에 뜨는 이름표.
 *
 * 이름표는 보이는 사람을 위한 것이라 화면 낭독기는 읽지 않는다(버튼의 aria-label이 알린다). title을 쓰지 않는 것은 키보드 초점에는
 * 뜨지 않고 늦게 뜨기 때문이다. 버튼은 children으로 받는다: 다른 기능의 버튼(마이크·카메라)도 같은 칸에 넣을 수 있게.
 */
export function RailItem({
  label,
  className,
  children,
}: {
  label: string
  className?: string
  children: ReactNode
}) {
  return (
    <div className={className ? `${styles.railItem} ${className}` : styles.railItem}>
      {children}
      <span className={styles.railTip} aria-hidden="true">
        {label}
      </span>
    </div>
  )
}
