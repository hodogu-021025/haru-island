import { useEffect, useState } from 'react'
import type { Placement } from './avatar/placement'
import { UNKNOWN_MEMBER } from './memberNames'
import { facingToward } from './movement'
import { useRemoteStore } from './sync/remoteStore'
import { getMyPosition } from './sync/reportMyPose'
import { isAtMeeting, MEETING_AUDIENCE_SEATS, MEETING_PRESENTER_SEAT } from './terrain/islandLayout'

/** 내가 회의 구역 안에 있는지 다시 재는 간격 (ms). 걸어서 들어오고 나가는 일이라 매 프레임 보지 않는다. */
const ZONE_CHECK_MS = 300

/**
 * 내가 지금 회의 구역(연설 단상 앞)에 서 있는지 (specs/world.md "회의 구역"). 회의를 여는 자리다.
 * 섬에 들어가 있지 않으면 false. 들어올 때와 나갈 때의 거리가 달라서(경계에서 깜빡이지 않게) 직전 값을 기억해 잰다.
 * 값이 바뀔 때만 다시 그린다.
 */
export function useInMeetingZone(): boolean {
  const islandId = useRemoteStore((state) => state.enteredIslandId)
  const [inZone, setInZone] = useState(false)

  useEffect(() => {
    if (islandId === null) return
    let wasIn = false
    const timer = window.setInterval(() => {
      const me = getMyPosition()
      wasIn = me !== null && isAtMeeting(wasIn, me.x, me.z)
      setInZone(wasIn)
    }, ZONE_CHECK_MS)
    return () => {
      window.clearInterval(timer)
      // 섬을 떠나면 앞 섬에서 잰 값을 지워서, 다음 섬에 들어가 처음 재기 전에 잠깐 남지 않게 한다.
      setInZone(false)
    }
  }, [islandId])

  return islandId !== null && inZone
}

/**
 * 회의 화면(대기 화면, 참석자 칸)에 사람을 늘어놓는 순서: 회의를 연 사람이 맨 앞, 나머지는 섬 멤버 순서.
 * 멤버 목록을 아직 받지 못했거나 목록이 낡아 참석자가 목록에 없으면, 그 참석자는 이름 없이("섬 멤버") 끝에 둔다.
 * 연 사람은 목록에 없어도 맨 앞이다.
 */
export function rosterOf(
  members: readonly { userId: number; nickname: string }[],
  attendees: readonly number[],
  hostId: number,
): { userId: number; nickname: string }[] {
  const listed = new Set(members.map((member) => member.userId))
  const everyone = [
    ...members,
    ...attendees
      .filter((userId) => !listed.has(userId))
      .map((userId) => ({ userId, nickname: UNKNOWN_MEMBER })),
  ]
  return [
    ...everyone.filter((member) => member.userId === hostId),
    ...everyone.filter((member) => member.userId !== hostId),
  ]
}

// 자리는 한 번만 만들어 둔다. 같은 자리는 늘 같은 객체라, 자리가 바뀌었는지를 그대로 비교할 수 있다 (useMeetingSession).
/** 발표자는 연설대 뒤에서 남쪽(듣는 사람 쪽, 카메라 쪽, +z)을 본다. */
const PRESENTER_SEAT: Placement = { ...MEETING_PRESENTER_SEAT, rotY: facingToward(0, 1) }
/**
 * 참여자는 모두 북쪽(연설대 쪽, −z)으로 나란히 선다. 연설대 가운데를 보게 돌리면 바깥 자리는 옆모습이 되는데, 회의 구도에서는
 * 참여자들의 뒷모습이 나란히 보여야 한다 (객석에서 무대를 보는 모습).
 */
const AUDIENCE_FACING = facingToward(0, -1)
const AUDIENCE_SEATS: Placement[] = MEETING_AUDIENCE_SEATS.map((seat) => ({
  ...seat,
  rotY: AUDIENCE_FACING,
}))

/**
 * 회의에 참석한 그 사람이 설 자리 (specs/world.md "회의 구도").
 *
 * - 지금 연설하는 사람(발표자)은 연설대 뒤의 발판에 선다.
 * - 나머지는 **섬 멤버 순서로 고정된** 자리에 선다: 연 사람을 뺀 멤버 목록에서 첫 사람이 첫 자리, 그다음 사람이 둘째 자리.
 *   지금 누가 참석했는지와 상관없이 사람마다 자리가 정해져 있어서, 사람이 오가도 남은 사람은 움직이지 않고 둘이 같은 자리를
 *   고르지도 않는다.
 * - 다른 사람이 연설하는 동안 **연 사람은 그 사람의 빈 자리**에 선다. 발언권을 넘기면 두 사람만 자리를 맞바꾸고 나머지는 그대로다.
 *
 * @param members 섬 멤버 (섬장이 먼저, 그다음 들어온 순서)
 * @param hostId 회의를 연 사람
 * @param presenterId 지금 연설하는 사람
 * @returns 멤버 목록에 없는 사람(목록을 받기 전, 방금 들어온 섬원)은 자리를 모르므로 null. 목록이 온 뒤에 세운다
 */
export function seatFor(
  members: readonly { userId: number }[],
  hostId: number,
  presenterId: number,
  userId: number,
): Placement | null {
  if (userId === presenterId) return PRESENTER_SEAT
  const seatOwner = userId === hostId ? presenterId : userId
  const index = members
    .filter((member) => member.userId !== hostId)
    .findIndex((member) => member.userId === seatOwner)
  if (index < 0) return null
  return AUDIENCE_SEATS[index % AUDIENCE_SEATS.length] ?? null
}
