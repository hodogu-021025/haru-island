import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { characterFaceUrl, CHARACTERS, PETS, petPreviewUrl } from './assets'
import { CHARACTER_LABELS, PET_LABELS } from './avatar/lookLabels'
import type { AvatarLook, LookChange } from './avatar/lookStore'
import styles from './AvatarPicker.module.css'

type Tab = 'character' | 'pet'

/** 목록 안에서 쓰는 키. 창 전체의 이동 입력(useKeyboardInput)으로 새지 않게 막는다. */
const PANEL_KEYS = new Set(['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight'])

/**
 * 캐릭터·펫 고르기 창. 섬 화면에서는 [메뉴]의 [캐릭터]로 연다. 고르면 바로 장면에 반영된다.
 *
 * - 바뀐 모습을 보며 고르게, 뒤를 어둡게 하지 않고 가운데의 내 아바타를 비켜 놓는다 (오른쪽 위, 좁은 화면은 아래). 골라도 닫지 않는다.
 * - 열리면 지금 고른 캐릭터에 포커스가 간다. [닫기], Esc, 창 밖을 누르면 닫힌다. 연 버튼으로 포커스를 돌려주는 것은 여는 쪽이 한다.
 * - 목록 안의 방향키는 목록 스크롤에 쓰고 아바타를 움직이지 않는다.
 *
 * @param look 지금 캐릭터와 펫
 * @param onChange 고를 때마다 바꾼 쪽만 받는다 (로그인했으면 서버에, 아니면 이 브라우저에 저장)
 * @param status 목록 위에 보여 줄 한 줄 (저장 중, 저장 실패 등)
 */
export function AvatarPicker({
  look,
  onChange,
  onClose,
  status,
}: {
  look: AvatarLook
  onChange: (change: LookChange) => void
  onClose: () => void
  status?: { text: string; error: boolean } | null
}) {
  const [tab, setTab] = useState<Tab>('character')
  const panelRef = useRef<HTMLDivElement>(null)
  const gridRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    gridRef.current?.querySelector<HTMLButtonElement>('[aria-pressed="true"]')?.focus()
  }, [])

  // 창 안의 빈 곳을 누르면 포커스가 창을 벗어나므로 Esc는 문서에서 받는다.
  useEffect(() => {
    const onPointerDown = (event: PointerEvent) => {
      if (!panelRef.current?.contains(event.target as Node)) onClose()
    }
    const onKeyDown = (event: globalThis.KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    document.addEventListener('pointerdown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('pointerdown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [onClose])

  const keepArrowKeys = (event: KeyboardEvent<HTMLDivElement>) => {
    if (PANEL_KEYS.has(event.key)) event.nativeEvent.stopPropagation()
  }

  return (
    <div
      ref={panelRef}
      className={styles.panel}
      role="dialog"
      aria-label="캐릭터와 펫 고르기"
      onKeyDown={keepArrowKeys}
    >
      <div className={styles.header}>
        <div className={styles.tabs} role="group" aria-label="고를 것">
          <button
            type="button"
            aria-pressed={tab === 'character'}
            onClick={() => setTab('character')}
          >
            캐릭터
          </button>
          <button type="button" aria-pressed={tab === 'pet'} onClick={() => setTab('pet')}>
            펫
          </button>
        </div>
        <button type="button" className={styles.close} aria-label="닫기" onClick={onClose}>
          ✕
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

      {/* 탭을 바꾸면 목록을 새로 그려 맨 위부터 보이게 한다 (key). */}
      <div key={tab} ref={gridRef} className={styles.grid}>
        {tab === 'character' ? (
          CHARACTERS.map((name) => (
            <Option
              key={name}
              label={CHARACTER_LABELS[name]}
              image={characterFaceUrl(name)}
              selected={name === look.character}
              onSelect={() => onChange({ character: name })}
            />
          ))
        ) : (
          <>
            <Option
              label="펫 없음"
              image={null}
              selected={look.pet === null}
              onSelect={() => onChange({ pet: null })}
            />
            {PETS.map((name) => (
              <Option
                key={name}
                label={PET_LABELS[name]}
                image={petPreviewUrl(name)}
                selected={name === look.pet}
                onSelect={() => onChange({ pet: name })}
              />
            ))}
          </>
        )}
      </div>
    </div>
  )
}

function Option({
  label,
  image,
  selected,
  onSelect,
}: {
  label: string
  /** 그림 주소. 없으면(펫 없음) ✕를 그린다 */
  image: string | null
  selected: boolean
  onSelect: () => void
}) {
  return (
    <button
      type="button"
      className={selected ? styles.optionSelected : styles.option}
      aria-pressed={selected}
      onClick={() => {
        if (!selected) onSelect()
      }}
    >
      {image ? (
        <img className={styles.preview} src={image} alt="" width={48} height={48} loading="lazy" />
      ) : (
        <span className={styles.none} aria-hidden="true">
          ✕
        </span>
      )}
      {label}
    </button>
  )
}
