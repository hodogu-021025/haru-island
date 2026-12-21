import { useIsland } from '@/features/island'
import type { CharacterName } from './assets'
import { lazyWindow } from './lazyWindow'
import type { IslandMemberInfo } from './meeting'
import { WindowLoading } from './WindowLoading'

/*
 * 3D 화면 위의 회의 화면 (specs/world.md "회의 화면").
 *
 * - 여는 곳은 둘이고 모두 WorldPage가 같은 상태로 연다: 회의 탁자 곁의 `[F] 회의 화면 열기`(InteractionPrompt)와 왼쪽 위 회의 안내의
 *   [회의 화면 열기] (MeetingNotice). 탁자 북쪽은 게시판 센서와 겹쳐 `[F]`가 캘린더로 뜰 수 있어 안내에도 버튼을 둔다.
 * - 창 안에 캘린더가 들어 있어 처음 열 때 받는다 (lazyWindow). 창이 열려 있는 동안 아바타를 멈추는 것은 WorldPage가 한다.
 */

const MeetingWindow = lazyWindow(
  () => import('./MeetingWindow').then((module) => module.MeetingWindow),
  '회의 화면을 열지 못했어요. 새로고침한 뒤 다시 열어 주세요.',
)

/** 멤버 목록을 받기 전에 넘길 빈 목록. 매 렌더 새 배열을 만들지 않게 하나를 둔다. */
const NO_MEMBERS: readonly IslandMemberInfo[] = []

export function IslandMeeting({
  open,
  islandId,
  myUserId,
  myCharacter,
  others,
  onClose,
}: {
  open: boolean
  /** 회의하는 섬. 아직 모르면(받는 중, 실패) null이고 열지 않는다 */
  islandId: number | null
  /** 내 회원 번호. 내 정보를 받기 전이면 null이고 열지 않는다 */
  myUserId: number | null
  myCharacter: CharacterName
  /** 회의 탁자 곁에 있는 다른 사람들 (meeting.ts의 useMeeting) */
  others: readonly number[]
  onClose: () => void
}) {
  // 이름표(useMemberNames)·섬 관리 창과 같은 캐시라 요청이 늘지 않는다. 발표자(섬장 먼저)와 이름을 정하는 데 쓴다.
  const { data } = useIsland(open ? islandId : null)
  if (!open || islandId === null || myUserId === null) return null
  return (
    <WindowLoading label="회의 화면을 여는 중">
      <MeetingWindow
        islandId={islandId}
        myUserId={myUserId}
        myCharacter={myCharacter}
        members={data?.members ?? NO_MEMBERS}
        others={others}
        onClose={onClose}
      />
    </WindowLoading>
  )
}
