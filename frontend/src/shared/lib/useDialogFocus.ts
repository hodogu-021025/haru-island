import { useEffect, useState, type RefObject } from 'react'

/**
 * 창(role="dialog")이 열리면 초점을 창 안으로 옮기고, 닫히면 열기 전에 초점이 있던 곳으로 돌려준다.
 * 키보드·화면 낭독기 사용자가 창이 열린 뒤에도 뒤의 버튼에 머물거나, 닫은 뒤 자리를 잃지 않게 한다.
 *
 * 창 안의 칸이 autoFocus로 먼저 초점을 가져갔으면 그대로 둔다. 창 패널에는 tabIndex={-1}을 줘야 초점을 받을 수 있다.
 * 창이 열릴 때 그려지는(닫히면 그리지 않는) 컴포넌트에서 부른다.
 *
 * @param panelRef 창 패널
 * @param enabled false면 아무것도 하지 않는다. 같은 화면을 다른 창 안에 끼워 넣어 초점을 바깥 창이 맡을 때 끈다 (기본 true)
 */
export function useDialogFocus(panelRef: RefObject<HTMLElement | null>, enabled = true): void {
  // 처음 그릴 때(화면에 붙기 전) 읽는다. 효과에서 읽으면 창 안 칸의 autoFocus가 이미 초점을 가져간 뒤라 연 버튼을 잃는다.
  const [before] = useState(() => document.activeElement)
  useEffect(() => {
    if (!enabled) return
    const panel = panelRef.current
    if (panel && !panel.contains(document.activeElement)) panel.focus()
    return () => {
      // 창이 아직 화면에 있으면(개발 모드 StrictMode의 다시 실행) 아무것도 하지 않는다. 여기서 돌려주면 창 안 칸의 autoFocus를 빼앗는다.
      if (panel?.isConnected) return
      // 닫는 사이 다른 곳(다음 창 등)으로 초점이 이미 갔으면 건드리지 않는다.
      const now = document.activeElement
      const lostFocus = now === null || now === document.body
      if (lostFocus && before instanceof HTMLElement && before.isConnected) before.focus()
    }
  }, [panelRef, before, enabled])
}
