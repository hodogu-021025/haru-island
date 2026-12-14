import { useEffect, useRef } from 'react'
import styles from './IslandModal.module.css'

interface ConfirmBarProps {
  /** 묻는 말. 무엇이 일어나는지 한 문장으로. */
  message: string
  /** 확인 버튼 글자 (예: "내보내기"). */
  confirmLabel: string
  onConfirm: () => void
  onCancel: () => void
}

/**
 * 섬 관리 창 안에서 묻는 확인 줄. 누른 버튼 자리에 펼쳐서 "정말 할까요?"를 묻는다.
 *
 * 브라우저 확인 창(window.confirm)은 띄우지 않는 환경(앱 안 브라우저 등)이 있어 거기서는 늘 "취소"가 되고,
 * 모양도 섬 화면과 따로 논다. 캘린더·관리자 화면처럼 화면 안에서 묻는다.
 *
 * 펼쳐지면 [그만두기]에 초점을 둔다. 되돌릴 수 없는 일이라 엔터를 바로 눌러도 실행되지 않게 한다.
 */
export function ConfirmBar({ message, confirmLabel, onConfirm, onCancel }: ConfirmBarProps) {
  const cancelRef = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    cancelRef.current?.focus()
  }, [])

  return (
    <div className={styles.confirmBar} role="group" aria-label="확인">
      <p className={styles.confirmText}>{message}</p>
      <div className={styles.buttonRow}>
        <button type="button" className={styles.dangerButton} onClick={onConfirm}>
          {confirmLabel}
        </button>
        <button ref={cancelRef} type="button" className={styles.secondaryButton} onClick={onCancel}>
          그만두기
        </button>
      </div>
    </div>
  )
}
