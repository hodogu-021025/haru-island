import { lazy, Suspense, useEffect } from 'react'
import type { CalendarModalProps } from '@/features/calendar'
import { isTyping } from './input/useKeyboardInput'
import { setMovementBlocked } from './input/inputStore'
import { useInteractionStore } from './interaction/interactionStore'
import styles from './WorldPage.module.css'

/*
 * 3D 화면에서 캘린더로 들어가는 입구 (specs/calendar.md, CONVENTIONS "3D 연동 지점").
 *
 * - 게시판 앞 센서에 들어가면 화면 아래에 `[F] 캘린더 열기`를 띄운다. F키나 그 버튼(모바일은 터치)으로 연다.
 * - 오른쪽 위 [캘린더] 바로가기 버튼은 WorldPage가 그리고 같은 onOpen을 부른다.
 * - 창이 열려 있는 동안은 아바타를 움직이지 않는다 (specs/trip.md: 지도를 끌어도 아바타가 움직이지 않음).
 * - 캘린더 창(FullCalendar, 여행 탭)은 처음 열 때 받는다. 섬 화면의 첫 로딩에 싣지 않는다.
 */

/** 받지 못했을 때(배포로 파일 이름이 바뀜, 네트워크) 보여 줄 창. lazy는 실패도 기억하므로 새로고침해야 다시 받는다. */
function CalendarLoadFailed({ onClose }: CalendarModalProps) {
  return (
    <div className={styles.calendarStatus} role="alert">
      <p className={styles.realtimeText}>캘린더를 열지 못했어요. 새로고침한 뒤 다시 열어 주세요.</p>
      <button type="button" className={styles.realtimeButton} onClick={onClose}>
        닫기
      </button>
    </div>
  )
}

const CalendarModal = lazy(() =>
  import('@/features/calendar').then(
    (module) => ({ default: module.CalendarModal }),
    () => ({ default: CalendarLoadFailed }),
  ),
)

export function IslandCalendar({
  open,
  islandId,
  onOpen,
  onClose,
}: {
  open: boolean
  /** 열 섬. 아직 모르면(받는 중, 실패) null이고 열지 않는다 */
  islandId: number | null
  onOpen: () => void
  onClose: () => void
}) {
  const nearBoard = useInteractionStore((state) => state.nearby === 'calendar')
  const canOpen = islandId !== null && !open

  useEffect(() => {
    setMovementBlocked(open)
    return () => setMovementBlocked(false)
  }, [open])

  useEffect(() => {
    if (!canOpen) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.code !== 'KeyF' || event.repeat || isTyping(event.target)) return
      if (event.ctrlKey || event.metaKey || event.altKey) return
      if (useInteractionStore.getState().nearby !== 'calendar') return
      event.preventDefault()
      onOpen()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [canOpen, onOpen])

  return (
    <>
      {nearBoard && !open && (
        <button type="button" className={styles.prompt} onClick={onOpen} disabled={!canOpen}>
          <kbd className={styles.promptKey}>F</kbd>
          캘린더 열기
        </button>
      )}
      {open && islandId !== null && (
        <Suspense
          fallback={
            <p className={styles.calendarStatus} role="status">
              캘린더를 여는 중…
            </p>
          }
        >
          <CalendarModal open islandId={islandId} onClose={onClose} />
        </Suspense>
      )}
    </>
  )
}
