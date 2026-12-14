import { useEffect, useRef, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import styles from './MemberShop.module.css'

export function ShopDialog({ onClose, children }: { onClose: () => void; children: ReactNode }) {
  const dialog = useRef<HTMLDialogElement>(null)
  const closeButton = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    const element = dialog.current
    element?.showModal()
    closeButton.current?.focus()
    return () => element?.close()
  }, [])

  return createPortal(
    <dialog
      ref={dialog}
      className={styles.dialog}
      aria-label="상점"
      onCancel={(event) => {
        event.preventDefault()
        onClose()
      }}
    >
      <div className={styles.dialogBar}>
        <button ref={closeButton} type="button" onClick={onClose}>
          닫기
        </button>
      </div>
      {children}
    </dialog>,
    document.body,
  )
}
