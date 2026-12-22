import { Html } from '@react-three/drei'
import { MemberVideo } from '@/features/media'
import type { MeetingRole } from '../meetingStore'
import styles from './AvatarVideo.module.css'

/** 발표자: 이름표 위로 영상 아래 끝까지의 높이 (m). 이름표 알약이 머리 위 0.15~0.55m라 그 바로 위에 둔다. */
const ABOVE_HEAD = 0.62
/** 참여자: 영상 가운데의 높이 (m, 발 기준). 가슴께라 영상이 몸을 덮고 이름표는 그 위에 그대로 보인다. */
const AUDIENCE_CENTER = 0.8

/** 말풍선과 같은 층에 둔다 (SpeechBubble과 같은 이유: 화면 버튼·안내·창 아래에 그려지게). */
const Z_INDEX_RANGE: [number, number] = [0, 0]

/**
 * 회의 구도일 때 아바타에 띄우는 그 사람의 카메라 영상 (specs/world.md "회의 구도").
 *
 * - 발표자는 머리 위(이름표 위)에 크게 띄운다.
 * - 참여자는 몸 자리에 작게 띄운다. 참여자는 화면 앞쪽에 등을 보이고 서는데, 머리 위에 띄우면 그 뒤의 연설대와 발표자를 가린다.
 *   몸을 덮으면 화면 아래쪽에 참여자들의 영상이 나란히 놓인다.
 * - 띄울 때만 drei Html을 붙인다 (말풍선과 같음): role이 null이면(회의 구도가 아님, 참여자가 아님, 받는 영상이 없음) 아무것도
 *   그리지 않아서, 매 프레임 DOM을 옮기는 비용이 영상이 보이는 동안만 든다.
 * - 영상은 근접 음성·화상이 받고 있는 것을 그대로 쓴다 (features/media의 MemberVideo).
 * - 아바타 group 안에 두면 아바타를 따라간다. 말풍선처럼 누르기를 막지 않는다.
 *
 * @param role 영상을 띄울 때의 역할 (meetingVideo.ts의 useMeetingVideoRole). null이면 띄우지 않는다
 * @param userId 그 사람의 회원 번호
 * @param mine 내 아바타인지. 내 영상은 미리 보기라 따로 부른다
 * @param headTop 아바타 기준점(발)에서 머리 꼭대기까지 (m). 이름표와 같은 값
 */
export function AvatarVideo({
  role,
  userId,
  mine = false,
  headTop,
}: {
  role: MeetingRole | null
  userId: number | null
  mine?: boolean
  headTop: number
}) {
  if (role === null || userId === null) return null
  return (
    <Html
      position={[0, role === 'presenter' ? headTop + ABOVE_HEAD : AUDIENCE_CENTER, 0]}
      zIndexRange={Z_INDEX_RANGE}
      pointerEvents="none"
    >
      <div className={role === 'presenter' ? styles.presenter : styles.audience}>
        <MemberVideo userId={mine ? 'me' : userId} fallback={null} />
      </div>
    </Html>
  )
}
