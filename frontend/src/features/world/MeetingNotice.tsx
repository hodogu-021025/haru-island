import type { MeetingStage } from './useMeetingSession'
import styles from './WorldPage.module.css'

/**
 * 섬 화면 왼쪽 위의 회의 참석 알림 (specs/world.md "회의 알림과 참석").
 *
 * - 회의가 열렸는데 내가 아직 참석하지 않았으면 섬 어디에 있든 보인다: "회의가 열렸어요 · 3명 참석"과 [참석].
 *   알림이자, 나중에 참석할 수 있게 회의가 끝날 때까지 남아 있는 참석 버튼이다.
 * - 회의를 여는 것은 화면 아래의 `[F] 회의 시작`(InteractionPrompt)이 맡는다. 터치 화면에서도 누르는 버튼이다.
 * - 내가 참석해 있는 동안에는 대기 화면(MeetingLobby)이나 회의 줄(MeetingHud)이 대신하므로 그리지 않는다.
 *
 * @param stage 내 화면에서 본 회의의 단계
 * @param running 열린 회의가 진행 중인지 (모으는 중이 아님)
 * @param count 참석한 사람 수
 * @param hostName 회의를 연 사람의 닉네임
 * @param canAct 버튼을 누를 수 있는지. 다른 창이 떠 있으면 잠근다
 */
export function MeetingNotice({
  stage,
  running,
  count,
  hostName,
  canAct,
  onJoin,
}: {
  stage: MeetingStage
  running: boolean
  count: number
  hostName: string
  canAct: boolean
  onJoin: () => void
}) {
  if (stage !== 'invited') return null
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
