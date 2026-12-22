import { Html } from '@react-three/drei'
import { MemberVideo } from '@/features/media'
import styles from './AvatarVideo.module.css'

/** 이름표 위로 영상 아래 끝까지의 높이 (m). 이름표 알약이 머리 위 0.15~0.55m라 그 바로 위에 둔다. */
const ABOVE_HEAD = 0.62

/** 말풍선과 같은 층에 둔다 (SpeechBubble과 같은 이유: 화면 버튼·안내·창 아래에 그려지게). */
const Z_INDEX_RANGE: [number, number] = [0, 0]

/**
 * 회의 구도일 때 발표자의 머리 위(이름표 위)에 띄우는 카메라 영상 (specs/world.md "회의 구도").
 *
 * - 참여자에게는 띄우지 않는다: 참여자의 영상은 왼쪽의 참석자 칸(MeetingTiles)에서 본다.
 * - 띄울 때만 drei Html을 붙인다 (말풍선과 같음): show가 false면(회의 구도가 아님, 발표자가 아님, 받는 영상이 없음) 아무것도
 *   그리지 않아서, 매 프레임 DOM을 옮기는 비용이 영상이 보이는 동안만 든다.
 * - 영상은 근접 음성·화상이 받고 있는 것을 그대로 쓴다 (features/media의 MemberVideo).
 * - 아바타 group 안에 두면 아바타를 따라간다. 말풍선처럼 누르기를 막지 않는다.
 *
 * @param show 띄울지 (presenterVideo.ts의 useShowsPresenterVideo)
 * @param userId 그 사람의 회원 번호
 * @param mine 내 아바타인지. 내 영상은 미리 보기라 따로 부른다
 * @param headTop 아바타 기준점(발)에서 머리 꼭대기까지 (m). 이름표와 같은 값
 */
export function AvatarVideo({
  show,
  userId,
  mine = false,
  headTop,
}: {
  show: boolean
  userId: number | null
  mine?: boolean
  headTop: number
}) {
  if (!show || userId === null) return null
  return (
    <Html position={[0, headTop + ABOVE_HEAD, 0]} zIndexRange={Z_INDEX_RANGE} pointerEvents="none">
      <div className={styles.frame}>
        <MemberVideo userId={mine ? 'me' : userId} fallback={null} />
      </div>
    </Html>
  )
}
