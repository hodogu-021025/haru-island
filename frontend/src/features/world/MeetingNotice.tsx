import type { MeetingStage } from './useMeetingSession'
import styles from './WorldPage.module.css'

/**
 * 섬 화면 왼쪽 위의 회의 안내 (specs/world.md "회의 알림과 참석").
 *
 * - 회의가 열렸는데 내가 아직 참석하지 않았으면 섬 어디에 있든 보인다: "회의가 열렸어요 · 3명 참석"과 [참석].
 *   알림이자, 나중에 참석할 수 있게 회의가 끝날 때까지 남아 있는 참석 버튼이다.
 * - 열린 회의가 없으면 회의 구역(연설 단상 앞)에 서 있는 동안에만 보인다: 섬장에게는 [회의 시작], 섬원에게는 섬장이 열어야 한다는 안내.
 *   [회의 시작]은 `[F] 회의 시작`과 같다. 터치 화면에는 F 키가 없어서 여기에도 둔다.
 * - 내가 참석해 있는 동안에는 대기 화면(MeetingLobby)이나 회의 줄(MeetingHud)이 대신하므로 그리지 않는다.
 *
 * @param stage 내 화면에서 본 회의의 단계
 * @param running 열린 회의가 진행 중인지 (모으는 중이 아님). stage가 invited일 때만 쓴다
 * @param count 참석한 사람 수
 * @param hostName 회의를 연 사람의 닉네임
 * @param inZone 내가 회의 구역에 서 있는지
 * @param isOwner 내가 섬장인지
 * @param canAct 버튼을 누를 수 있는지. 다른 창이 떠 있으면 잠근다
 */
export function MeetingNotice({
  stage,
  running,
  count,
  hostName,
  inZone,
  isOwner,
  canAct,
  onStart,
  onJoin,
}: {
  stage: MeetingStage
  running: boolean
  count: number
  hostName: string
  inZone: boolean
  isOwner: boolean
  canAct: boolean
  onStart: () => void
  onJoin: () => void
}) {
  if (stage === 'invited') {
    return (
      <div className={`${styles.meeting} ${styles.meetingInvite}`} role="status">
        <p className={styles.meetingTitle}>
          <span className={styles.meetingDot} aria-hidden="true" />
          {running ? '회의 중' : '회의가 열렸어요'} · {count}명 참석
        </p>
        <p className={styles.meetingNames}>
          {hostName}님이 연 회의예요. 참석하면 연설대 앞 내 자리로 옮겨져요.
        </p>
        <button type="button" className={styles.meetingStart} onClick={onJoin} disabled={!canAct}>
          참석
        </button>
      </div>
    )
  }
  if (stage !== 'none' || !inZone) return null
  return (
    <div className={styles.meeting} role="status">
      <p className={styles.meetingTitle}>
        <span className={styles.meetingDot} aria-hidden="true" />
        연설 단상
      </p>
      {isOwner ? (
        <>
          <p className={styles.meetingNames}>회의를 열면 섬에 있는 섬원에게 알려요.</p>
          <button
            type="button"
            className={styles.meetingStart}
            onClick={onStart}
            disabled={!canAct}
          >
            회의 시작
          </button>
        </>
      ) : (
        <p className={styles.meetingNames}>섬장이 회의를 열면 참석할 수 있어요.</p>
      )}
    </div>
  )
}
