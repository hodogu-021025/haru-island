import { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import styles from './ChatPanel.module.css'

/** 메뉴 자리를 잡을 때 쓰는 크기. 화면 끝에 닿으면 안쪽으로 밀거나 닉네임 위로 올린다. */
const MENU_WIDTH = 170
const MENU_HEIGHT = 44
const GAP = 4

function menuPlace(button: HTMLElement): { left: number; top: number } {
  const rect = button.getBoundingClientRect()
  const below = rect.bottom + GAP
  return {
    left: Math.max(GAP, Math.min(rect.left, window.innerWidth - MENU_WIDTH - GAP)),
    top: below + MENU_HEIGHT > window.innerHeight ? rect.top - GAP - MENU_HEIGHT : below,
  }
}

/** 닉네임이 채팅 목록에서 보이는 자리에 있는지 (스크롤로 밀려나지 않았는지). */
function isInList(button: HTMLElement): boolean {
  const list = button.closest('ol')?.getBoundingClientRect()
  const rect = button.getBoundingClientRect()
  return list !== undefined && rect.bottom > list.top && rect.top < list.bottom
}

/**
 * 채팅 목록의 다른 사람 닉네임. 오른쪽 버튼으로 누르면 [귓속말] 메뉴가 뜬다. 휴대폰과 키보드에서도 쓸 수 있게 그냥 눌러도 뜬다.
 *
 * 메뉴는 채팅 목록의 스크롤에 잘리지 않게 body에 그린다 (createPortal). 새 메시지가 와서 목록이 움직이면 닉네임을 따라가고,
 * 닉네임이 목록 밖으로 나가거나 바깥을 누르거나 Esc를 누르면 닫힌다.
 *
 * @param present 그 사람이 지금 이 섬에 있는지. 없으면 귓속말을 보낼 수 없어 [귓속말] 대신 까닭을 보여 준다
 * @param onWhisper [귓속말]을 골랐다
 */
export function NicknameButton({
  nickname,
  present,
  onWhisper,
}: {
  nickname: string
  present: boolean
  onWhisper: () => void
}) {
  const buttonRef = useRef<HTMLButtonElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)
  const [place, setPlace] = useState<{ left: number; top: number } | null>(null)
  const open = place !== null

  const openMenu = () => {
    if (buttonRef.current) setPlace(menuPlace(buttonRef.current))
  }

  useEffect(() => {
    if (!open) return
    menuRef.current?.querySelector('button')?.focus()
    const close = () => setPlace(null)
    const onPointerDown = (event: PointerEvent) => {
      if (!(event.target instanceof Node)) return
      if (menuRef.current?.contains(event.target) || buttonRef.current?.contains(event.target))
        return
      close()
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape' && event.key !== 'Tab') return
      // 메뉴만 닫고 닉네임으로 돌아간다. 뒤의 다른 것(펼친 [메뉴] 등)까지 닫히지 않게 한다.
      event.preventDefault()
      event.stopPropagation()
      close()
      buttonRef.current?.focus()
    }
    const follow = () => {
      const button = buttonRef.current
      if (!button) return
      if (isInList(button)) {
        setPlace(menuPlace(button))
        return
      }
      // 초점이 메뉴와 함께 사라지지 않게 닉네임으로 돌린다. 읽던 자리가 되돌아가지 않게 스크롤은 하지 않는다.
      if (menuRef.current?.contains(document.activeElement)) button.focus({ preventScroll: true })
      close()
    }
    window.addEventListener('pointerdown', onPointerDown, { capture: true })
    window.addEventListener('keydown', onKeyDown, { capture: true })
    window.addEventListener('scroll', follow, { capture: true })
    window.addEventListener('resize', follow)
    return () => {
      window.removeEventListener('pointerdown', onPointerDown, { capture: true })
      window.removeEventListener('keydown', onKeyDown, { capture: true })
      window.removeEventListener('scroll', follow, { capture: true })
      window.removeEventListener('resize', follow)
    }
  }, [open])

  return (
    <>
      <button
        ref={buttonRef}
        type="button"
        className={styles.nickname}
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => (open ? setPlace(null) : openMenu())}
        onContextMenu={(event) => {
          event.preventDefault()
          openMenu()
        }}
      >
        {nickname}
      </button>
      {place !== null &&
        createPortal(
          <div
            ref={menuRef}
            className={styles.nicknameMenu}
            style={place}
            role="menu"
            aria-label={`${nickname}님`}
          >
            <button
              type="button"
              role="menuitem"
              className={styles.nicknameMenuItem}
              aria-disabled={!present}
              onClick={() => {
                if (!present) return
                setPlace(null)
                onWhisper()
              }}
            >
              {present ? '귓속말' : '지금 이 섬에 없어요'}
            </button>
          </div>,
          document.body,
        )}
    </>
  )
}
