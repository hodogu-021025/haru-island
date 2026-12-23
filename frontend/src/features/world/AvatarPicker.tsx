import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { HaruLoader, windowStyles } from '@/shared/ui'
import { characterFaceUrl, CHARACTERS, FREE_CHARACTERS, PETS, petPreviewUrl } from './assets'
import { CHARACTER_LABELS, PET_LABELS } from './avatar/lookLabels'
import type { AvatarLook, LookChange } from './avatar/lookStore'
import styles from './AvatarPicker.module.css'

export type PickerTab = 'character' | 'pet'

/** 목록 안에서 쓰는 키. 창 전체의 이동 입력(useKeyboardInput)으로 새지 않게 막는다. */
const PANEL_KEYS = new Set(['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight'])

/**
 * 캐릭터·펫 고르기 창. 섬 화면에서는 [메뉴]의 [캐릭터]로 연다. 고르면 바로 장면에 반영된다.
 *
 * - 바뀐 모습을 보며 고르게, 뒤를 어둡게 하지 않고 가운데의 내 아바타를 비켜 놓는다 (오른쪽 위, 좁은 화면은 아래). 골라도 닫지 않는다.
 * - 열리면 지금 고른 캐릭터에 포커스가 간다. [닫기], Esc, 창 밖을 누르면 닫힌다. 연 버튼으로 포커스를 돌려주는 것은 여는 쪽이 한다.
 * - 목록 안의 방향키는 목록 스크롤에 쓰고 아바타를 움직이지 않는다.
 *
 * - 뽑지 않은 것은 자물쇠와 함께 흐리게, 목록 뒤쪽에 보인다. 누르면 상점의 뽑기로 간다 (specs/shop.md "캐릭터·펫 뽑기").
 *
 * @param look 지금 캐릭터와 펫
 * @param drawn 뽑아 가진 모델 이름. null이면 모르는 것이라 잠그지 않는다 (서버가 다시 확인한다)
 * @param loading 뽑아 가진 것을 받는 중. 자물쇠가 나중에 나타나 순서가 바뀌지 않게, 받을 때까지 목록을 그리지 않는다
 * @param onDraw 잠긴 것을 눌렀을 때. 보고 있던 탭을 받는다
 * @param onChange 고를 때마다 바꾼 쪽만 받는다 (로그인했으면 서버에, 아니면 이 브라우저에 저장)
 * @param status 목록 위에 보여 줄 한 줄 (저장 중, 저장 실패 등)
 */
export function AvatarPicker({
  look,
  onChange,
  onClose,
  status,
  drawn = null,
  loading = false,
  onDraw,
}: {
  look: AvatarLook
  onChange: (change: LookChange) => void
  onClose: () => void
  status?: { text: string; error: boolean } | null
  drawn?: ReadonlySet<string> | null
  loading?: boolean
  onDraw?: (tab: PickerTab) => void
}) {
  const [tab, setTab] = useState<PickerTab>('character')
  const panelRef = useRef<HTMLDivElement>(null)
  const gridRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    gridRef.current?.querySelector<HTMLButtonElement>('[aria-pressed="true"]')?.focus()
  }, [loading])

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

  // 지금 쓰는 것은 보유 기록이 없어도 잠그지 않는다 (서버도 그대로 두게 한다).
  const isLocked = (name: string) =>
    drawn !== null &&
    onDraw !== undefined &&
    !drawn.has(name) &&
    name !== look.character &&
    name !== look.pet &&
    !(FREE_CHARACTERS as readonly string[]).includes(name)
  const unlockedFirst = <Name extends string>(names: readonly Name[]) =>
    names.toSorted((a, b) => Number(isLocked(a)) - Number(isLocked(b)))

  const keepArrowKeys = (event: KeyboardEvent<HTMLDivElement>) => {
    if (PANEL_KEYS.has(event.key)) event.nativeEvent.stopPropagation()
  }

  return (
    <div
      ref={panelRef}
      className={`${windowStyles.window} ${styles.panel}`}
      role="dialog"
      aria-label="캐릭터와 펫 고르기"
      onKeyDown={keepArrowKeys}
    >
      <div className={styles.header}>
        <div className={windowStyles.tabs} role="group" aria-label="고를 것">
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
        <button type="button" className={windowStyles.close} onClick={onClose}>
          닫기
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

      {loading && <HaruLoader label="가진 캐릭터와 펫을 확인하는 중" />}

      {/* 탭을 바꾸면 목록을 새로 그려 맨 위부터 보이게 한다 (key). */}
      <div key={tab} ref={gridRef} className={styles.grid}>
        {loading ? null : tab === 'character' ? (
          unlockedFirst(CHARACTERS).map((name) => (
            <Option
              key={name}
              label={CHARACTER_LABELS[name]}
              image={characterFaceUrl(name)}
              selected={name === look.character}
              locked={isLocked(name)}
              onSelect={() =>
                isLocked(name) ? onDraw?.('character') : onChange({ character: name })
              }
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
            {unlockedFirst(PETS).map((name) => (
              <Option
                key={name}
                label={PET_LABELS[name]}
                image={petPreviewUrl(name)}
                selected={name === look.pet}
                locked={isLocked(name)}
                onSelect={() => (isLocked(name) ? onDraw?.('pet') : onChange({ pet: name }))}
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
  locked = false,
  onSelect,
}: {
  label: string
  /** 그림 주소. 없으면(펫 없음) ✕를 그린다 */
  image: string | null
  selected: boolean
  /** 아직 뽑지 않아 쓸 수 없다 */
  locked?: boolean
  onSelect: () => void
}) {
  return (
    <button
      type="button"
      className={selected ? styles.optionSelected : styles.option}
      aria-pressed={selected}
      aria-label={locked ? `${label}, 잠김. 상점에서 뽑기` : undefined}
      data-locked={locked}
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
      {locked && (
        <svg className={styles.lock} viewBox="0 0 24 24" fill="none" aria-hidden="true">
          <rect x="5" y="11" width="14" height="9" rx="2" fill="currentColor" />
          <path d="M8 11V8a4 4 0 0 1 8 0v3" stroke="currentColor" strokeWidth="2.2" />
        </svg>
      )}
    </button>
  )
}
