import { useState, type InputHTMLAttributes } from 'react'
import { LockIcon } from './icons'
import styles from './AuthPage.module.css'

type PasswordInputProps = Omit<InputHTMLAttributes<HTMLInputElement>, 'type' | 'className'>

/**
 * 비밀번호 입력칸. 왼쪽에 자물쇠 아이콘이 있다. 오른쪽 눈 버튼으로 입력한 글자를 보이거나 가린다. 처음에는 가려져 있고 빗금 친 눈이 보인다.
 *
 * 버튼은 type="button"이라 눌러도 폼을 보내지 않는다. 화면 낭독기는 aria-label·aria-pressed로 지금 상태를 읽는다.
 */
export function PasswordInput(props: PasswordInputProps) {
  const [visible, setVisible] = useState(false)

  return (
    <div className={styles.inputWrap}>
      <span className={styles.leadingIcon}>
        <LockIcon />
      </span>
      <input
        {...props}
        className={`${styles.input} ${styles.withIcon} ${styles.passwordInput}`}
        type={visible ? 'text' : 'password'}
      />
      <button
        type="button"
        className={styles.reveal}
        onClick={() => setVisible((shown) => !shown)}
        aria-label={visible ? '비밀번호 숨기기' : '비밀번호 보기'}
        aria-pressed={visible}
        aria-controls={props.id}
      >
        {/* 아이콘은 지금 상태를 보여 준다: 가려져 있으면 빗금 친 눈, 보이면 뜬 눈. */}
        {visible ? <EyeIcon /> : <EyeOffIcon />}
      </button>
    </div>
  )
}

function EyeIcon() {
  return (
    <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true" focusable="false">
      <path
        d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinejoin="round"
      />
      <circle cx="12" cy="12" r="3" fill="none" stroke="currentColor" strokeWidth="1.8" />
    </svg>
  )
}

function EyeOffIcon() {
  return (
    <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true" focusable="false">
      <path
        d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinejoin="round"
      />
      <circle cx="12" cy="12" r="3" fill="none" stroke="currentColor" strokeWidth="1.8" />
      <path d="M4 4l16 16" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
    </svg>
  )
}
