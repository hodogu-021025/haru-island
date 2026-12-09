import { useEffect } from 'react'
import { isWindowOpen } from './input/inputStore'
import { isTyping } from './input/useKeyboardInput'
import { useInteractionStore } from './interaction/interactionStore'
import { lazyWindow } from './lazyWindow'
import { WindowLoading } from './WindowLoading'
import styles from './WorldPage.module.css'

/*
 * 3D 화면에서 캘린더로 들어가는 입구 (specs/calendar.md, CONVENTIONS "3D 연동 지점").
 *
 * - 게시판 앞 센서에 들어가면 화면 아래에 `[F] 캘린더 열기`를 띄운다. F키나 그 버튼(모바일은 터치)으로 연다.
 * - 오른쪽 위 [캘린더] 바로가기와 AI 창의 "캘린더로 넘기기"는 WorldPage가 같은 상태로 연다.
 * - 창이 열려 있는 동안 아바타를 멈추는 것은 WorldPage가 한다 (창이 여럿이라 한곳에서). 다른 기능의 창(aria-modal)이 떠 있어도 F를 쉰다.
 * - 창이 떠 있는 동안 [F] 안내는 숨기지 않고 잠근다: 닫을 때 그 버튼으로 초점을 돌려줄 수 있게 (WorldPage).
 */

const CalendarModal = lazyWindow(
  () => import('@/features/calendar').then((module) => module.CalendarModal),
  '캘린더를 열지 못했어요. 새로고침한 뒤 다시 열어 주세요.',
)

/** 열린 캘린더. newScheduleTitle이 있으면 그 제목으로 새 일정 입력 화면을 띄운다 (AI가 실패했을 때, specs/ai.md). */
export type CalendarRequest = { newScheduleTitle?: string }

export function IslandCalendar({
  calendar,
  islandId,
  canOpen,
  onOpen,
  onClose,
}: {
  /** 열려 있으면 그 요청, 닫혀 있으면 null */
  calendar: CalendarRequest | null
  /** 열 섬. 아직 모르면(받는 중, 실패) null이고 열지 않는다 */
  islandId: number | null
  /** 다른 창(AI 섬지기 등)이 떠 있지 않아서 게시판 앞 [F]로 열 수 있는지. 떠 있으면 [F] 안내를 잠근다 */
  canOpen: boolean
  onOpen: () => void
  onClose: () => void
}) {
  const nearBoard = useInteractionStore((state) => state.nearby === 'calendar')
  const ready = canOpen && islandId !== null

  useEffect(() => {
    if (!ready) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.code !== 'KeyF' || event.repeat || isTyping(event.target)) return
      if (event.ctrlKey || event.metaKey || event.altKey) return
      if (useInteractionStore.getState().nearby !== 'calendar' || isWindowOpen()) return
      event.preventDefault()
      onOpen()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [ready, onOpen])

  return (
    <>
      {nearBoard && (
        <button type="button" className={styles.prompt} onClick={onOpen} disabled={!ready}>
          <kbd className={styles.promptKey}>F</kbd>
          캘린더 열기
        </button>
      )}
      {calendar && islandId !== null && (
        <WindowLoading label="캘린더를 여는 중…">
          <CalendarModal
            open
            islandId={islandId}
            onClose={onClose}
            newScheduleTitle={calendar.newScheduleTitle}
          />
        </WindowLoading>
      )}
    </>
  )
}
