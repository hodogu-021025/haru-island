import { lazyWindow } from './lazyWindow'
import { WindowLoading } from './WindowLoading'

/*
 * 3D 화면 위의 캘린더 창 (specs/calendar.md, CONVENTIONS "3D 연동 지점").
 *
 * - 여는 곳은 셋이고 모두 WorldPage가 같은 상태로 연다: 게시판 앞 `[F] 캘린더 열기`(InteractionPrompt), 오른쪽 세로 줄의 [캘린더] 바로가기,
 *   AI 창의 "캘린더로 넘기기".
 * - 창이 열려 있는 동안 아바타를 멈추는 것도 WorldPage가 한다 (창이 여럿이라 한곳에서).
 */

const CalendarModal = lazyWindow(
  () => import('@/features/calendar').then((module) => module.CalendarModal),
  '캘린더를 열지 못했어요. 새로고침한 뒤 다시 열어 주세요.',
)

/**
 * 열린 캘린더 (specs/ai.md).
 * - newScheduleTitle: 그 제목으로 새 일정 입력 화면을 띄운다 (AI가 실패했을 때)
 * - initialDate: 그 날('YYYY-MM-DD')이 든 달을 연다 (AI 일정 조회의 [캘린더에서 보기])
 */
export type CalendarRequest = { newScheduleTitle?: string; initialDate?: string }

export function IslandCalendar({
  calendar,
  islandId,
  onClose,
}: {
  /** 열려 있으면 그 요청, 닫혀 있으면 null */
  calendar: CalendarRequest | null
  /** 열 섬. 아직 모르면(받는 중, 실패) null이고 열지 않는다 */
  islandId: number | null
  onClose: () => void
}) {
  if (!calendar || islandId === null) return null
  return (
    <WindowLoading label="캘린더를 여는 중">
      <CalendarModal
        open
        islandId={islandId}
        onClose={onClose}
        newScheduleTitle={calendar.newScheduleTitle}
        initialDate={calendar.initialDate}
      />
    </WindowLoading>
  )
}
