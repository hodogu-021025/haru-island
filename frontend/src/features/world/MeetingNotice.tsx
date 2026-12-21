import type { Meeting } from './meeting'
import { UNKNOWN_MEMBER } from './memberNames'
import styles from './WorldPage.module.css'

/**
 * 섬 화면 왼쪽 위의 회의 안내 (specs/world.md "회의 탁자"). 내가 회의 탁자 곁에 서 있는 동안에만 보인다:
 * 혼자면 "회의 탁자 · 아직 혼자예요", 다른 사람도 곁에 있으면 "회의 중 · 3명"과 이름.
 *
 * 누가 곁에 있는지는 섬 화면이 한 번 재서 넘긴다 (meeting.ts). 소리는 바꾸지 않는다: 탁자에 모이면 근접 음성의 거리 규칙
 * (specs/media.md)대로 서로 들린다.
 * [회의 화면 열기]는 탁자 곁의 `[F] 회의 화면 열기`와 같은 창을 연다. 탁자 북쪽은 게시판 센서와 겹쳐 `[F]`가 캘린더로 뜰 수 있어서,
 * 어디에 서 있어도 열 수 있게 여기에도 둔다.
 *
 * @param meeting 지금 회의 탁자 곁의 사람들
 * @param names userId → 닉네임 (섬 멤버 목록)
 * @param canOpen 회의 화면을 열 수 있는지. 다른 창이 떠 있거나 섬·내 정보를 받기 전이면 버튼을 잠근다
 */
export function MeetingNotice({
  meeting,
  names,
  canOpen,
  onOpen,
}: {
  meeting: Meeting
  names: Record<number, string>
  canOpen: boolean
  onOpen: () => void
}) {
  if (!meeting.joined) return null

  const alone = meeting.others.length === 0
  return (
    <div className={styles.meeting} role="status">
      <p className={styles.meetingTitle}>
        <span className={styles.meetingDot} aria-hidden="true" />
        {alone ? '회의 탁자 · 아직 혼자예요' : `회의 중 · ${meeting.others.length + 1}명`}
      </p>
      {!alone && (
        <p className={styles.meetingNames}>
          나, {meeting.others.map((userId) => names[userId] ?? UNKNOWN_MEMBER).join(', ')}
        </p>
      )}
      <button type="button" className={styles.meetingOpen} onClick={onOpen} disabled={!canOpen}>
        회의 화면 열기
      </button>
    </div>
  )
}
