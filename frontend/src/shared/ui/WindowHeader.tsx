import type { ReactNode, Ref } from 'react'
import styles from './Window.module.css'

type Props = {
  title: string
  /** 창의 aria-labelledby가 가리킬 번호 */
  titleId?: string
  /** 화면을 바꾼 뒤 제목으로 초점을 옮길 때 */
  titleRef?: Ref<HTMLHeadingElement>
  subtitle?: ReactNode
  /** 제목 왼쪽 (창 안에서 앞 화면으로 돌아가는 버튼) */
  leading?: ReactNode
  /** 제목과 [닫기] 사이 */
  children?: ReactNode
  /** 안 주면 [닫기]를 그리지 않는다 */
  onClose?: () => void
  closeDisabled?: boolean
}

/** 창의 머리: 왼쪽에 제목, 오른쪽 끝에 [닫기]. windowStyles.window를 붙인 창 안의 맨 위에 둔다. */
export function WindowHeader({
  title,
  titleId,
  titleRef,
  subtitle,
  leading,
  children,
  onClose,
  closeDisabled = false,
}: Props) {
  return (
    <header className={styles.header}>
      {leading}
      <div className={styles.titleGroup}>
        <h2 ref={titleRef} id={titleId} className={styles.title} tabIndex={-1}>
          {title}
        </h2>
        {subtitle && <p className={styles.subtitle}>{subtitle}</p>}
      </div>
      {children}
      {onClose && (
        <button type="button" className={styles.close} onClick={onClose} disabled={closeDisabled}>
          닫기
        </button>
      )}
    </header>
  )
}
