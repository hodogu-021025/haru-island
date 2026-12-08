import type { InputHTMLAttributes, ReactNode } from 'react'
import styles from './AuthPage.module.css'

type IconInputProps = Omit<InputHTMLAttributes<HTMLInputElement>, 'className'> & {
  /** 입력칸 왼쪽 아이콘 (icons.tsx). */
  icon: ReactNode
}

/** 왼쪽에 아이콘이 있는 입력칸. 칸 이름은 화면에 보이지 않는 label이 맡고, 빈 칸에는 placeholder로 무엇을 넣는지 보여 준다. */
export function IconInput({ icon, ...props }: IconInputProps) {
  return (
    <div className={styles.inputWrap}>
      <span className={styles.leadingIcon}>{icon}</span>
      <input {...props} className={`${styles.input} ${styles.withIcon}`} />
    </div>
  )
}
