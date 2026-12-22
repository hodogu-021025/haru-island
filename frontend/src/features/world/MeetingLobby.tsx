import { characterFaceUrl, type CharacterName } from './assets'
import { UNKNOWN_MEMBER } from './memberNames'
import { RealtimeNotice } from './RealtimeNotice'
import { useRemoteStore } from './sync/remoteStore'
import styles from './WorldPage.module.css'

/**
 * 회의 대기 화면 (specs/world.md "회의 알림과 참석"). 회의에 참석했고 연 사람이 아직 진행하지 않은 동안 화면 가운데에 뜬다.
 *
 * 섬 멤버를 한 줄로 보여 준다: 맨 왼쪽이 회의를 연 사람, 그 오른쪽이 나머지(섬 멤버 순서). 칸마다 위에 닉네임, 안에 캐릭터 얼굴이 있고,
 * 참석 전이면 회색, 참석하면 색이 들어온다. 얼굴은 지금 섬에 들어와 있는 사람만 안다 (캐릭터는 입장할 때 받는다): 섬에 없는 멤버는
 * 얼굴 없이 빈 칸으로 둔다.
 *
 * 뒤의 섬 화면은 가려서 누를 수 없다. 닫기는 없다: 연 사람은 진행하거나 취소하고, 참석한 사람은 기다리거나 나간다.
 * 실시간 연결이 끊기면 버튼이 듣지 않으므로(요청을 보내지 못함), 왼쪽 위의 연결 안내(다시 연결 버튼)를 이 안에도 띄운다:
 * 뒤의 것은 가려져 누를 수 없다. 다시 연결되면 서버의 상태를 새로 받아 화면이 맞춰진다.
 *
 * 멤버 목록을 아직 받지 못했거나 목록이 낡아 참석자가 목록에 없으면, 그 참석자는 이름 없이("섬 멤버") 줄 끝에 둔다.
 * 연 사람은 목록에 없어도 맨 왼쪽이다.
 *
 * @param members 섬 멤버 (섬장이 먼저, 그다음 들어온 순서)
 * @param hostId 회의를 연 사람. 맨 왼쪽에 둔다
 * @param hostName 연 사람의 닉네임 (참석한 사람에게 누가 진행하는지 알린다)
 * @param attendees 참석한 사람들
 * @param myUserId 내 회원 번호
 * @param myCharacter 내 캐릭터 (나는 remoteStore에 없다)
 * @param isHost 내가 회의를 연 사람인지
 * @param onProceed 회의를 진행한다 (연 사람)
 * @param onCancel 회의를 취소한다 (연 사람). 모두의 대기 화면이 닫힌다
 * @param onLeave 참석을 그만둔다 (참석한 사람)
 */
export function MeetingLobby({
  members,
  hostId,
  hostName,
  attendees,
  myUserId,
  myCharacter,
  isHost,
  onProceed,
  onCancel,
  onLeave,
}: {
  members: readonly { userId: number; nickname: string }[]
  hostId: number
  hostName: string
  attendees: readonly number[]
  myUserId: number | null
  myCharacter: CharacterName
  isHost: boolean
  onProceed: () => void
  onCancel: () => void
  onLeave: () => void
}) {
  const looks = useRemoteStore((state) => state.looks)
  const here = new Set(attendees)
  const listed = new Set(members.map((member) => member.userId))
  const everyone = [
    ...members,
    ...attendees
      .filter((userId) => !listed.has(userId))
      .map((userId) => ({ userId, nickname: UNKNOWN_MEMBER })),
  ]
  // 연 사람을 맨 앞으로 옮기고, 나머지는 순서를 그대로 둔다.
  const cards = [
    ...everyone.filter((member) => member.userId === hostId),
    ...everyone.filter((member) => member.userId !== hostId),
  ]

  return (
    <div className={styles.lobbyBackdrop}>
      <div
        className={styles.lobby}
        role="dialog"
        aria-modal="true"
        aria-labelledby="meeting-lobby-title"
      >
        <h2 id="meeting-lobby-title" className={styles.lobbyTitle}>
          회의 준비 중
        </h2>
        <p className={styles.lobbyStatus} role="status">
          {members.length === 0
            ? '섬 멤버를 불러오는 중…'
            : `${cards.length}명 중 ${attendees.length}명 참석`}
        </p>
        <RealtimeNotice />
        <ul className={styles.lobbyMembers}>
          {cards.map((member) => {
            const character =
              member.userId === myUserId ? myCharacter : looks[member.userId]?.character
            const present = here.has(member.userId)
            return (
              <li
                key={member.userId}
                className={`${styles.lobbyMember} ${member.userId === hostId ? styles.lobbyHost : ''} ${present ? '' : styles.lobbyAbsent}`}
              >
                <span className={styles.lobbyName}>{member.nickname}</span>
                <span className={styles.lobbyFace}>
                  {character && <img src={characterFaceUrl(character)} alt="" draggable={false} />}
                </span>
                <span className={styles.lobbyState}>{present ? '참석' : '참석 전'}</span>
              </li>
            )
          })}
        </ul>
        {isHost ? (
          <div className={styles.lobbyActions}>
            <button type="button" className={styles.lobbyPrimary} onClick={onProceed} autoFocus>
              회의 진행
            </button>
            <button type="button" className={styles.lobbySecondary} onClick={onCancel}>
              회의 취소
            </button>
          </div>
        ) : (
          <div className={styles.lobbyActions}>
            <p className={styles.lobbyWaiting}>{hostName}님이 회의를 진행하면 시작돼요.</p>
            <button type="button" className={styles.lobbySecondary} onClick={onLeave} autoFocus>
              나가기
            </button>
          </div>
        )}
      </div>
    </div>
  )
}
