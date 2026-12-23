import { useIsMutating } from '@tanstack/react-query'
import { useEffect, useRef, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import { windowStyles } from '@/shared/ui'
import { shopKeys } from './queries'
import styles from './MemberShop.module.css'

/**
 * 상점 창. Esc로 닫는다. 구매나 뽑기를 처리하는 중에는 닫지 않는다: 닫아도 그대로 진행돼 조개가 빠지는데, 결과 문구를 볼 수 없게 된다.
 */
export function ShopDialog({ onClose, children }: { onClose: () => void; children: ReactNode }) {
  const dialog = useRef<HTMLDialogElement>(null)
  // 상점의 키로 거는 요청은 조개를 쓰는 구매와 뽑기뿐이다 (shopKeys.purchase·draw).
  const spending = useIsMutating({ mutationKey: shopKeys.root }) > 0

  useEffect(() => {
    const element = dialog.current
    element?.showModal()
    return () => element?.close()
  }, [])

  return createPortal(
    <dialog
      ref={dialog}
      className={`${windowStyles.window} ${styles.dialog}`}
      aria-label="상점"
      onKeyDown={(event) => {
        // 안쪽 화면이 이미 처리한 Esc(충전 화면에서 상점으로 돌아가기 등)는 창을 닫지 않는다.
        if (event.key !== 'Escape' || event.nativeEvent.isComposing || event.defaultPrevented)
          return
        // 구매 중에 Esc를 연달아 누르면 Chromium은 두 번째 닫기(cancel)를 막지 못한다. 키에서 막아 닫기 요청이 생기지 않게 한다.
        event.preventDefault()
        event.stopPropagation()
        if (!spending && !event.repeat) onClose()
      }}
      onCancel={(event) => {
        event.preventDefault()
        if (!spending) onClose()
      }}
      // 그래도 브라우저가 창을 닫았으면 화면 상태도 닫는다. 창만 닫히면 섬의 버튼과 이동이 잠긴 채 남는다.
      onClose={(event) => {
        if (!event.currentTarget.open) onClose()
      }}
    >
      {children}
    </dialog>,
    document.body,
  )
}
