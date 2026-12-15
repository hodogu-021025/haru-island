import { useIsMutating } from '@tanstack/react-query'
import { useEffect, useRef, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import styles from './MemberShop.module.css'

/**
 * 상점 창. Esc로 닫는다. 구매를 처리하는 중에는 닫지 않는다: 닫아도 구매는 그대로 진행돼 조개가 빠지는데, 결과 문구를 볼 수 없게 된다.
 */
export function ShopDialog({ onClose, children }: { onClose: () => void; children: ReactNode }) {
  const dialog = useRef<HTMLDialogElement>(null)
  // 상점의 구매 요청 키(['member-shop', 회원, 'purchase'])의 앞부분. 이 키로 거는 요청은 구매뿐이다.
  const purchasing = useIsMutating({ mutationKey: ['member-shop'] }) > 0

  useEffect(() => {
    const element = dialog.current
    element?.showModal()
    return () => element?.close()
  }, [])

  return createPortal(
    <dialog
      ref={dialog}
      className={styles.dialog}
      aria-label="상점"
      onCancel={(event) => {
        event.preventDefault()
        if (!purchasing) onClose()
      }}
    >
      {children}
    </dialog>,
    document.body,
  )
}
