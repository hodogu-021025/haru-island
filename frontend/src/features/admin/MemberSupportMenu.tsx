import { useEffect, useId, useRef, useState } from 'react'
import styles from './MemberSupportMenu.module.css'

export function MemberSupportMenu({
  buttonClassName,
  noticesDisabled,
  onOpen,
}: {
  buttonClassName?: string
  noticesDisabled?: boolean
  onOpen: (kind: 'notices' | 'inquiries', opener: HTMLButtonElement) => void
}) {
  const menu = useRef<HTMLDivElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)
  const listId = useId()
  const [expanded, setExpanded] = useState(false)

  useEffect(() => {
    if (!expanded) return
    function closeOnOutsidePress(event: PointerEvent) {
      if (event.target instanceof Node && !menu.current?.contains(event.target)) {
        setExpanded(false)
      }
    }
    document.addEventListener('pointerdown', closeOnOutsidePress)
    return () => document.removeEventListener('pointerdown', closeOnOutsidePress)
  }, [expanded])

  function choose(kind: 'notices' | 'inquiries') {
    if (!trigger.current) return
    setExpanded(false)
    onOpen(kind, trigger.current)
  }

  return (
    <div
      ref={menu}
      className={styles.menu}
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget)) setExpanded(false)
      }}
      onKeyDown={(event) => {
        if (!expanded || event.key !== 'Escape') return
        event.preventDefault()
        event.stopPropagation()
        setExpanded(false)
        trigger.current?.focus()
      }}
    >
      <button
        ref={trigger}
        type="button"
        className={`${buttonClassName ?? ''} ${styles.trigger}`}
        aria-label="더보기"
        aria-expanded={expanded}
        aria-controls={listId}
        onClick={() => setExpanded((value) => !value)}
      >
        <span aria-hidden="true" className={styles.dots} />
      </button>
      <div id={listId} className={styles.items} hidden={!expanded}>
        <button type="button" disabled={noticesDisabled} onClick={() => choose('notices')}>
          공지사항
        </button>
        <button type="button" onClick={() => choose('inquiries')}>
          내 문의
        </button>
      </div>
    </div>
  )
}
