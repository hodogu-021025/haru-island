import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react'
import { CHARACTERS, PETS, petPreviewUrl } from './assets'
import { CHARACTER_LABELS, PET_LABELS } from './avatar/lookLabels'
import type { AvatarLook, LookChange } from './avatar/lookStore'
import styles from './AvatarPicker.module.css'

type Panel = 'character' | 'pet'

/** 목록 안에서 쓰는 키. 창 전체의 이동 입력(useKeyboardInput)으로 새지 않게 막는다. */
const PANEL_KEYS = new Set(['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight'])

/**
 * 시안 화면 왼쪽 아래의 캐릭터·펫 고르기. 버튼을 누르면 목록이 위로 열리고, 고르면 바로 장면에 반영된다.
 *
 * - 목록이 열리면 지금 고른 것에 포커스가 간다. 고르거나 Esc를 누르면 목록을 닫고 그 목록을 연 버튼으로 포커스를 돌려준다.
 * - 목록은 화면에서는 버튼 위에 보이지만 DOM에서는 버튼 뒤에 둔다: Tab으로 버튼에서 바로 목록으로 넘어가게.
 * - 목록 안의 방향키는 목록 스크롤에 쓰고 아바타를 움직이지 않는다. 목록을 닫으면 방향키가 다시 아바타를 움직인다
 *   (버튼은 입력칸이 아니라서 포커스가 버튼에 있어도 이동 입력을 막지 않는다).
 *
 * @param look 지금 캐릭터와 펫
 * @param onChange 고를 때마다 바꾼 쪽만 받는다 (로그인했으면 서버에, 아니면 이 브라우저에 저장)
 * @param status 버튼 위에 보여 줄 한 줄 (저장 중, 저장 실패 등)
 */
export function AvatarPicker({
  look,
  onChange,
  status,
}: {
  look: AvatarLook
  onChange: (change: LookChange) => void
  status?: { text: string; error: boolean } | null
}) {
  const [open, setOpen] = useState<Panel | null>(null)
  const rootRef = useRef<HTMLDivElement>(null)
  const panelRef = useRef<HTMLDivElement>(null)
  const toggleRefs = useRef<Record<Panel, HTMLButtonElement | null>>({ character: null, pet: null })
  const panelId = useId()

  const close = (returnFocus: boolean) => {
    if (returnFocus && open) toggleRefs.current[open]?.focus()
    setOpen(null)
  }

  // 열리면 지금 고른 것에 포커스를 준다.
  useEffect(() => {
    if (!open) return
    panelRef.current?.querySelector<HTMLButtonElement>('[aria-pressed="true"]')?.focus()
  }, [open])

  // 목록 밖을 누르면 닫는다 (포커스는 누른 곳으로 간다).
  useEffect(() => {
    if (!open) return
    const onPointerDown = (event: PointerEvent) => {
      if (!rootRef.current?.contains(event.target as Node)) setOpen(null)
    }
    document.addEventListener('pointerdown', onPointerDown)
    return () => document.removeEventListener('pointerdown', onPointerDown)
  }, [open])

  const onPanelKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key === 'Escape') {
      event.stopPropagation()
      close(true)
    } else if (PANEL_KEYS.has(event.key)) {
      event.nativeEvent.stopPropagation()
    }
  }

  const choose = (change: LookChange) => {
    onChange(change)
    close(true)
  }

  return (
    <div className={styles.picker} ref={rootRef}>
      <div className={styles.buttons}>
        <button
          type="button"
          ref={(element) => {
            toggleRefs.current.character = element
          }}
          className={open === 'character' ? styles.toggleOpen : styles.toggle}
          aria-expanded={open === 'character'}
          aria-controls={open === 'character' ? panelId : undefined}
          onClick={() => setOpen(open === 'character' ? null : 'character')}
        >
          <span className={styles.toggleLabel}>캐릭터</span>
          <span className={styles.toggleValue}>{CHARACTER_LABELS[look.character]}</span>
        </button>
        <button
          type="button"
          ref={(element) => {
            toggleRefs.current.pet = element
          }}
          className={open === 'pet' ? styles.toggleOpen : styles.toggle}
          aria-expanded={open === 'pet'}
          aria-controls={open === 'pet' ? panelId : undefined}
          onClick={() => setOpen(open === 'pet' ? null : 'pet')}
        >
          <span className={styles.toggleLabel}>펫</span>
          <span className={styles.toggleValue}>{look.pet ? PET_LABELS[look.pet] : '없음'}</span>
        </button>
      </div>

      {status && (
        <p
          className={status.error ? styles.statusError : styles.status}
          role={status.error ? 'alert' : 'status'}
        >
          {status.text}
        </p>
      )}

      {open && (
        <div
          id={panelId}
          ref={panelRef}
          className={styles.panel}
          role="group"
          aria-label={open === 'character' ? '캐릭터 고르기' : '펫 고르기'}
          onKeyDown={onPanelKeyDown}
        >
          <div className={styles.grid}>
            {open === 'character' &&
              CHARACTERS.map((name) => (
                <button
                  key={name}
                  type="button"
                  className={name === look.character ? styles.optionSelected : styles.option}
                  aria-pressed={name === look.character}
                  onClick={() => choose({ character: name })}
                >
                  {CHARACTER_LABELS[name]}
                </button>
              ))}
            {open === 'pet' && (
              <>
                <button
                  type="button"
                  className={look.pet === null ? styles.optionSelected : styles.option}
                  aria-pressed={look.pet === null}
                  onClick={() => choose({ pet: null })}
                >
                  <span className={styles.none} aria-hidden="true">
                    ✕
                  </span>
                  펫 없음
                </button>
                {PETS.map((name) => (
                  <button
                    key={name}
                    type="button"
                    className={name === look.pet ? styles.optionSelected : styles.option}
                    aria-pressed={name === look.pet}
                    onClick={() => choose({ pet: name })}
                  >
                    <img
                      className={styles.preview}
                      src={petPreviewUrl(name)}
                      alt=""
                      width={40}
                      height={40}
                    />
                    {PET_LABELS[name]}
                  </button>
                ))}
              </>
            )}
          </div>
        </div>
      )}
    </div>
  )
}
