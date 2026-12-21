import { useEffect, useState } from 'react'
import { useRemoteStore } from '../sync/remoteStore'
import { getMyPosition } from '../sync/reportMyPose'
import { isAtMeetingTable } from '../terrain/islandLayout'
import styles from '../WorldPage.module.css'

/** 탁자 곁에 누가 있는지 다시 보는 간격 (ms). 걸어서 들어오고 나가는 일이라 매 프레임 볼 필요가 없다 (음성의 거리 계산과 같은 간격). */
const CHECK_INTERVAL_MS = 300

/** 내가 탁자 곁에 있는지와, 함께 있는 다른 사람들 (userId, 번호 순). */
type Meeting = { joined: boolean; others: number[] }

const NOT_JOINED: Meeting = { joined: false, others: [] }

function sameMeeting(a: Meeting, b: Meeting) {
  return (
    a.joined === b.joined &&
    a.others.length === b.others.length &&
    a.others.every((userId, index) => userId === b.others[index])
  )
}

/**
 * 섬 화면 왼쪽 위의 회의 안내 (specs/world.md "회의 탁자"). 내가 회의 탁자 곁에 서 있는 동안에만 보인다:
 * 혼자면 "회의 탁자 · 아직 혼자예요", 다른 사람도 곁에 있으면 "회의 중 · 3명"과 이름.
 *
 * 누가 곁에 있는지는 화면마다 좌표로 따로 잰다 (서버에 회의 상태가 없다). 다른 사람은 마지막으로 받은 목표 좌표로 재고,
 * 들어온 뒤 아직 움직이지 않은 사람(좌표를 받기 전이라 가운데에 그려지는 사람)은 세지 않는다.
 * 소리는 바꾸지 않는다: 탁자에 모이면 근접 음성의 거리 규칙(specs/media.md)대로 서로 들린다.
 *
 * @param names userId → 닉네임 (섬 멤버 목록). 없는 사람은 "섬 멤버"로 적는다
 */
export function MeetingBadge({ names }: { names: Record<number, string> }) {
  const islandId = useRemoteStore((state) => state.enteredIslandId)
  const [meeting, setMeeting] = useState<Meeting>(NOT_JOINED)

  useEffect(() => {
    if (islandId === null) return
    // 직전에 곁에 있던 사람. 들어올 때와 나갈 때의 거리가 달라서 기억해 둔다.
    let wasJoined = false
    let wasAt = new Set<number>()
    const timer = window.setInterval(() => {
      const me = getMyPosition()
      const { userIds, poses } = useRemoteStore.getState()
      const at = new Set<number>()
      for (const userId of userIds) {
        const pose = poses[userId]
        if (!pose || pose.seq < 0) continue
        if (isAtMeetingTable(wasAt.has(userId), pose.x, pose.z)) at.add(userId)
      }
      wasAt = at
      wasJoined = me !== null && isAtMeetingTable(wasJoined, me.x, me.z)
      const next: Meeting = { joined: wasJoined, others: [...at].sort((a, b) => a - b) }
      // 같은 값이면 앞의 객체를 그대로 돌려줘서 다시 그리지 않는다.
      setMeeting((before) => (sameMeeting(before, next) ? before : next))
    }, CHECK_INTERVAL_MS)
    return () => {
      window.clearInterval(timer)
      // 섬을 떠나면 앞 섬에서 잰 값을 지워서, 다음 섬에 들어가 처음 재기 전에 잠깐 보이지 않게 한다.
      setMeeting(NOT_JOINED)
    }
  }, [islandId])

  if (islandId === null || !meeting.joined) return null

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
