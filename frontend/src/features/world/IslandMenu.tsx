import {
  useEffect,
  useId,
  useRef,
  useState,
  type ButtonHTMLAttributes,
  type MouseEvent,
  type ReactNode,
} from 'react'
import { InviteCountBadge } from '@/features/island'
import { RailItem } from './RailItem'
import { MenuIcon } from './railIcons'
import styles from './WorldPage.module.css'

/** 누르면 메뉴를 닫을 항목. 잠긴 버튼과, 누른 뒤에도 메뉴를 열어 둘 버튼(data-keep-open, 로그아웃)은 뺀다. */
const CLOSING_ITEM = 'a, button:not(:disabled, [aria-disabled="true"], [data-keep-open])'

/**
 * 세로 줄 맨 위의 [메뉴] (가로줄 셋). 누르면 왼쪽으로 펼쳐져 자주 쓰지 않는 버튼들(IslandMenuItem)을 보여 준다.
 *
 * - 항목을 누르거나, 바깥을 누르거나, Esc를 누르거나, Tab으로 벗어나면 닫힌다. 닫혀도 항목은 붙여 둔다(hidden): 섬 이동의 잠깐 잠금이 남게.
 * - 항목을 누르면 먼저 [메뉴]로 초점을 옮긴다. 누른 항목은 메뉴와 함께 숨으므로, 연 창을 닫을 때 초점이 [메뉴]로 돌아오게 하려는 것이다.
 * - 메뉴를 펼치지 않아도 초대가 온 것을 알 수 있게 받은 초대 개수를 버튼에도 띄운다.
 *
 * @param blocked 창이 떠 있어 뒤의 버튼을 막는 동안. 펼쳐져 있었으면 닫는다
 */
export function IslandMenu({ blocked, children }: { blocked: boolean; children: ReactNode }) {
  const rootRef = useRef<HTMLDivElement>(null)
  const triggerRef = useRef<HTMLButtonElement>(null)
  const panelId = useId()
  const [expanded, setExpanded] = useState(false)
  if (blocked && expanded) setExpanded(false)

  useEffect(() => {
    if (!expanded) return
    const closeOnOutsidePress = (event: PointerEvent) => {
      if (event.target instanceof Node && !rootRef.current?.contains(event.target)) {
        setExpanded(false)
      }
    }
    document.addEventListener('pointerdown', closeOnOutsidePress)
    return () => document.removeEventListener('pointerdown', closeOnOutsidePress)
  }, [expanded])

  // 항목의 onClick보다 먼저(capture) 초점을 옮긴다: WorldPage가 그때 초점이 있는 곳을 창을 연 버튼으로 기억한다.
  const closeOnChoose = (event: MouseEvent<HTMLDivElement>) => {
    if (!(event.target instanceof Element) || !event.target.closest(CLOSING_ITEM)) return
    triggerRef.current?.focus()
    setExpanded(false)
  }

  return (
    <RailItem label="메뉴" className={styles.menu}>
      <div
        ref={rootRef}
        onBlur={(event) => {
          const next = event.relatedTarget
          if (next && !event.currentTarget.contains(next)) setExpanded(false)
        }}
        onKeyDown={(event) => {
          if (!expanded || event.key !== 'Escape') return
          event.preventDefault()
          event.stopPropagation()
          setExpanded(false)
          triggerRef.current?.focus()
        }}
      >
        <button
          ref={triggerRef}
          type="button"
          className={styles.railButton}
          aria-expanded={expanded}
          aria-controls={panelId}
          onClick={() => setExpanded((value) => !value)}
        >
          <MenuIcon />
          {/* aria-label 대신 숨긴 글자로 이름을 붙인다: 그래야 배지의 "받은 초대 N건"까지 버튼 이름으로 함께 읽힌다. */}
          <span className={styles.srOnly}>메뉴</span>
          <span className={styles.railBadge}>
            <InviteCountBadge />
          </span>
        </button>
        <div
          id={panelId}
          className={styles.menuPanel}
          hidden={!expanded}
          onClickCapture={closeOnChoose}
        >
          {children}
        </div>
      </div>
    </RailItem>
  )
}

/** [메뉴] 안의 한 칸: 동그라미 아이콘과 그 아래 이름. 링크로 쓸 때는 IslandMenuItemFace를 링크 안에 넣는다. */
export function IslandMenuItem({
  label,
  icon,
  badge,
  danger = false,
  ...button
}: {
  label: string
  icon: ReactNode
  badge?: ReactNode
  /** 동그라미에 빨간 테두리를 두른다 (로그아웃) */
  danger?: boolean
  'data-keep-open'?: boolean
} & Omit<ButtonHTMLAttributes<HTMLButtonElement>, 'type' | 'className' | 'children'>) {
  return (
    <button type="button" className={styles.menuItem} {...button}>
      <IslandMenuItemFace label={label} icon={icon} badge={badge} danger={danger} />
    </button>
  )
}

export function IslandMenuItemFace({
  label,
  icon,
  badge,
  danger = false,
}: {
  label: string
  icon: ReactNode
  badge?: ReactNode
  danger?: boolean
}) {
  return (
    <>
      <span className={danger ? `${styles.menuCircle} ${styles.menuDanger}` : styles.menuCircle}>
        {icon}
      </span>
      <span>{label}</span>
      {badge && <span className={styles.railBadge}>{badge}</span>}
    </>
  )
}
