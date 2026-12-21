import { useMeeting } from './meeting'
import styles from './WorldPage.module.css'

/**
 * 섬 화면 왼쪽 위의 회의 안내 (specs/world.md "회의 탁자"). 내가 회의 탁자 곁에 서 있는 동안에만 보인다:
 * 혼자면 "회의 탁자 · 아직 혼자예요", 다른 사람도 곁에 있으면 "회의 중 · 3명"과 이름.
 *
 * 누가 곁에 있는지는 meeting.ts가 잰다. 소리는 바꾸지 않는다: 탁자에 모이면 근접 음성의 거리 규칙(specs/media.md)대로 서로 들린다.
 *
 * @param names userId → 닉네임 (섬 멤버 목록). 없는 사람은 "섬 멤버"로 적는다
 */
export function MeetingNotice({ names }: { names: Record<number, string> }) {
  const meeting = useMeeting()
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
          나, {meeting.others.map((userId) => names[userId] ?? '섬 멤버').join(', ')}
        </p>
      )}
    </div>
  )
}
