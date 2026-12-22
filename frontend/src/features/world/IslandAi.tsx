import { KEEPER_FACE_URL } from './assets'
import type { CalendarRequest } from './IslandCalendar'
import { lazyWindow } from './lazyWindow'
import { RailItem } from './RailItem'
import { WindowLoading } from './WindowLoading'
import styles from './WorldPage.module.css'

/*
 * 3D 화면의 AI 섬지기 입구 (specs/ai.md, CONVENTIONS "3D 연동 지점").
 *
 * - 화면 오른쪽 아래의 [AI 섬지기] 동그라미 버튼(섬지기의 토끼 얼굴)으로 AI 창을 연다. 섬지기 NPC에게 [F]로 말을 걸어도(keeper/IslandKeeper) 같은 창이 열린다.
 * - AI 창은 캘린더로 넘길 때 스스로 닫히므로, 여기서는 캘린더를 열라고 알리기만 한다:
 *   [일정 만들기]가 422·429·503으로 실패하면 인식한 글자를 제목으로 새 일정 입력 화면을, 조회 답의 [캘린더에서 보기]는 조회한
 *   기간이 든 달을, 조회 실패는 캘린더 처음 화면을 연다.
 */

const AiWindow = lazyWindow(
  () => import('@/features/ai').then((module) => module.AiWindow),
  'AI 섬지기를 열지 못했어요. 새로고침한 뒤 다시 열어 주세요.',
)

export function IslandAi({
  open,
  islandId,
  canOpen,
  onOpen,
  onClose,
  onOpenCalendar,
}: {
  open: boolean
  /** 열 섬. 아직 모르면(받는 중, 실패) null이고 버튼을 잠근다 */
  islandId: number | null
  /** 다른 창이 떠 있지 않은지. 떠 있으면 버튼을 잠근다 (숨기지 않음: 닫을 때 이 버튼으로 초점을 돌려주려고) */
  canOpen: boolean
  onOpen: () => void
  onClose: () => void
  /** 캘린더를 연다. 제목이 있으면 그 제목으로 새 일정 입력 화면을, 날짜가 있으면 그 날이 든 달을 띄운다 */
  onOpenCalendar: (request?: CalendarRequest) => void
}) {
  return (
    <>
      <RailItem label="AI 섬지기" className={styles.aiItem}>
        <button
          type="button"
          className={`${styles.railButton} ${styles.aiButton}`}
          onClick={onOpen}
          disabled={!canOpen || islandId === null}
          aria-label="AI 섬지기"
        >
          <img className={styles.aiFace} src={KEEPER_FACE_URL} alt="" draggable={false} />
        </button>
      </RailItem>
      {open && islandId !== null && (
        <WindowLoading label="AI 섬지기를 여는 중">
          <AiWindow
            open
            islandId={islandId}
            onClose={onClose}
            onFallbackToScheduleForm={(title) => onOpenCalendar({ newScheduleTitle: title })}
            onOpenCalendar={(from) => onOpenCalendar({ initialDate: from })}
          />
        </WindowLoading>
      )}
    </>
  )
}
