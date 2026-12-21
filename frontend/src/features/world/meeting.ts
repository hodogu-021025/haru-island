import { useEffect, useState } from 'react'
import { PROXIMITY_INTERVAL_MS } from '@/features/media'
import { useRemoteStore } from './sync/remoteStore'
import { getMyPosition } from './sync/reportMyPose'
import { isAtMeetingTable } from './terrain/islandLayout'

/** 회의 탁자 곁의 사람들: 내가 곁에 있는지와, 곁에 있는 다른 사람들 (userId, 번호 순). */
export type Meeting = { joined: boolean; others: number[] }

const NOT_JOINED: Meeting = { joined: false, others: [] }

/**
 * 회의의 발표자. 참여자 중 섬 멤버 순서(섬장이 먼저, 그다음 들어온 순서)가 가장 앞선 사람이다: 섬장이 있으면 섬장, 없으면 먼저 들어온
 * 사람. 화면마다 같은 목록으로 같은 사람을 고르므로 서버가 정해 주지 않아도 모두 같은 발표자를 본다.
 * 멤버 목록을 아직 받지 못했거나 참여자가 목록에 없으면(방금 들어온 섬원) 회원 번호가 가장 작은 참여자로 한다.
 *
 * @param members 섬 멤버 (순서대로)
 * @param participants 회의 탁자 곁에 있는 사람들 (나 포함)
 * @returns 발표자의 회원 번호. 참여자가 없으면 null
 */
export function choosePresenter(
  members: readonly { userId: number }[],
  participants: readonly number[],
): number | null {
  if (participants.length === 0) return null
  const here = new Set(participants)
  const first = members.find((member) => here.has(member.userId))
  return first ? first.userId : Math.min(...participants)
}

function sameMeeting(a: Meeting, b: Meeting) {
  return (
    a.joined === b.joined &&
    a.others.length === b.others.length &&
    a.others.every((userId, index) => userId === b.others[index])
  )
}

/**
 * 지금 회의 탁자 곁에 누가 있는지 (specs/world.md "회의 탁자"). 섬에 들어가 있지 않으면 아무도 없는 것으로 돌려준다.
 *
 * 서버에 회의 상태가 없어서 화면마다 좌표로 따로 잰다. 걸어서 들어오고 나가는 일이라 매 프레임 보지 않고, 근접 음성이 거리를 재는
 * 간격(PROXIMITY_INTERVAL_MS)에 맞춘다: 탁자에 모여 서로 들리기 시작하는 때와 안내가 뜨는 때가 어긋나지 않게 한다.
 * 다른 사람은 마지막으로 받은 목표 좌표로 재고, 들어와서 아직 좌표를 보내지 않은 사람(seq -1)은 세지 않는다.
 * 값이 바뀔 때만 새 객체를 돌려줘서, 쓰는 화면이 0.3초마다 다시 그려지지 않는다.
 */
export function useMeeting(): Meeting {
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
      setMeeting((before) => (sameMeeting(before, next) ? before : next))
    }, PROXIMITY_INTERVAL_MS)
    return () => {
      window.clearInterval(timer)
      // 섬을 떠나면 앞 섬에서 잰 값을 지워서, 다음 섬에 들어가 처음 재기 전에 잠깐 남지 않게 한다.
      setMeeting(NOT_JOINED)
    }
  }, [islandId])

  return islandId === null ? NOT_JOINED : meeting
}
