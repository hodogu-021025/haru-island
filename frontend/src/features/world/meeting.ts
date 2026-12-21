import { useEffect, useState } from 'react'
import { PROXIMITY_INTERVAL_MS } from '@/features/media'
import type { Placement } from './avatar/placement'
import { facingToward } from './movement'
import { useRemoteStore } from './sync/remoteStore'
import { getMyPosition } from './sync/reportMyPose'
import {
  isAtMeeting,
  MEETING_AUDIENCE_SEATS,
  MEETING_PRESENTER_SEAT,
  PODIUM_FORWARD,
} from './terrain/islandLayout'

/** 회의 구역(연설 단상 앞) 안의 사람들: 내가 안에 있는지와, 안에 있는 다른 사람들 (userId, 번호 순). */
export type Meeting = { joined: boolean; others: number[] }

const NOT_JOINED: Meeting = { joined: false, others: [] }

function sameMeeting(a: Meeting, b: Meeting) {
  return (
    a.joined === b.joined &&
    a.others.length === b.others.length &&
    a.others.every((userId, index) => userId === b.others[index])
  )
}

/**
 * 지금 회의 구역(연설 단상 앞)에 누가 있는지 (specs/world.md "회의 구역"). 섬에 들어가 있지 않으면 아무도 없는 것으로 돌려준다.
 *
 * 섬 화면이 한 번만 부르고(useMeetingSession), 회의 안내·`[F] 회의 시작`·회의 구도가 모두 이 값을 쓴다. 따로 재면 재는 때가
 * 달라서 안내에는 있는 사람이 회의 구도에는 없을 수 있다.
 *
 * 서버에 회의 상태가 없어서 화면마다 좌표로 따로 잰다. 걸어서 들어오고 나가는 일이라 매 프레임 보지 않고, 근접 음성이 거리를 재는
 * 간격(PROXIMITY_INTERVAL_MS)에 맞춘다: 연설 단상 앞에 모여 서로 들리기 시작하는 때와 안내가 뜨는 때가 어긋나지 않게 한다.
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
        if (isAtMeeting(wasAt.has(userId), pose.x, pose.z)) at.add(userId)
      }
      wasAt = at
      wasJoined = me !== null && isAtMeeting(wasJoined, me.x, me.z)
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

/**
 * 회의의 발표자: 참여자 중 섬 멤버 순서(섬장이 먼저, 그다음 들어온 순서)가 가장 앞선 사람. 섬장이 회의 구역에 있으면 섬장, 없으면
 * 먼저 들어온 사람이다.
 *
 * 화면마다 같은 목록으로 같은 사람을 고르므로, 서버가 정해 주지 않아도 모두 같은 발표자를 본다.
 * 멤버 목록에 있는 참여자가 없으면(목록을 아직 받지 못했거나 방금 들어온 섬원뿐) 회원 번호가 가장 작은 참여자로 한다.
 *
 * @param members 섬 멤버 (순서대로)
 * @param participants 회의 구역 안에 있는 사람들 (나 포함)
 * @returns 발표자의 회원 번호. 참여자가 없으면 null
 */
export function presenterOf(
  members: readonly { userId: number }[],
  participants: readonly number[],
): number | null {
  if (participants.length === 0) return null
  const here = new Set(participants)
  return members.find((member) => here.has(member.userId))?.userId ?? Math.min(...participants)
}

// 자리는 한 번만 만들어 둔다. 같은 자리는 늘 같은 객체라, 자리가 바뀌었는지를 그대로 비교할 수 있다 (useMeetingSession).
/** 발표자는 연설대 뒤에서 정면(듣는 사람 쪽, 카메라 쪽)을 본다. */
const PRESENTER_SEAT: Placement = {
  ...MEETING_PRESENTER_SEAT,
  rotY: facingToward(PODIUM_FORWARD.x, PODIUM_FORWARD.z),
}
/**
 * 참여자는 모두 연설대 쪽으로 나란히 선다 (정면의 반대). 연설대 가운데를 보게 돌리면 바깥 자리는 옆모습이 되는데, 회의 구도에서는
 * 카메라를 켜지 않은 참여자의 뒷모습이 그 자리에 보여야 한다.
 */
const AUDIENCE_FACING = facingToward(-PODIUM_FORWARD.x, -PODIUM_FORWARD.z)
const AUDIENCE_SEATS: Placement[] = MEETING_AUDIENCE_SEATS.map((seat) => ({
  ...seat,
  rotY: AUDIENCE_FACING,
}))

/**
 * 회의 구도에서 그 사람이 설 자리 (specs/world.md "회의 구도").
 *
 * - 발표자는 연설대 뒤의 발판에 선다.
 * - 나머지는 **섬 멤버 순서로 고정된** 방석에 선다: 섬장 다음 사람이 첫 자리, 그다음 사람이 둘째 자리. 지금 누가 와 있는지와
 *   상관없이 사람마다 자리가 정해져 있어서, 사람이 오가도 남은 사람은 움직이지 않고 둘이 같은 자리를 고르지도 않는다.
 *   섬장은 회의 구역에 있으면 늘 발표자라 참여자 자리가 없다.
 *
 * @returns 멤버 목록에 없는 사람(목록을 받기 전, 방금 들어온 섬원)은 자리를 모르므로 null. 발표자라도 옮기지 않는다: 목록 없이 고른
 *   발표자는 목록이 오면 바뀔 수 있어서, 그때 한 번만 옮긴다
 */
export function seatFor(
  members: readonly { userId: number }[],
  presenterId: number,
  userId: number,
): Placement | null {
  const index = members.findIndex((member) => member.userId === userId)
  if (index < 0) return null
  if (userId === presenterId) return PRESENTER_SEAT
  // 섬장(0번)이 발표자가 아닌 일은 없지만(회의 구역에 있으면 늘 맨 앞), 그래도 자리를 못 찾으면 옮기지 않는다.
  return AUDIENCE_SEATS[(index - 1) % AUDIENCE_SEATS.length] ?? null
}
