import { useEffect, useState } from 'react'
import { create } from 'zustand'
import type { useIsland } from '@/features/island'
import { PROXIMITY_INTERVAL_MS } from '@/features/media'
import { facingToward } from './movement'
import { useRemoteStore } from './sync/remoteStore'
import { getMyPosition } from './sync/reportMyPose'
import {
  isAtMeetingTable,
  MEETING_AUDIENCE_SEATS,
  MEETING_PRESENTER_SEAT,
  MEETING_TABLE,
} from './terrain/islandLayout'

/** 회의 탁자 곁의 사람들: 내가 곁에 있는지와, 곁에 있는 다른 사람들 (userId, 번호 순). */
export type Meeting = { joined: boolean; others: number[] }

/** 섬 멤버 한 명 (섬 기능이 주는 섬 정보의 members 한 칸: userId, nickname, role). */
export type IslandMemberInfo = NonNullable<ReturnType<typeof useIsland>['data']>['members'][number]

const NOT_JOINED: Meeting = { joined: false, others: [] }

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
 * 섬 화면(WorldPage)이 한 번만 부르고, 회의 안내·`[F] 회의 시작`·회의 구도가 모두 이 값을 쓴다. 따로 재면 재는 때가 달라서
 * 안내에는 있는 사람이 회의 구도에는 없을 수 있다.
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

/**
 * 회의 참여자를 섬 멤버 순서(섬장이 먼저, 그다음 들어온 순서)로 줄 세운다. **맨 앞이 발표자**다: 섬장이 탁자에 있으면 섬장, 없으면
 * 먼저 들어온 사람.
 *
 * 화면마다 같은 목록으로 같은 순서를 만들므로, 서버가 정해 주지 않아도 모두 같은 발표자를 본다.
 * 멤버 목록에 없는 사람(목록을 아직 받지 못했거나 방금 들어온 섬원)은 뒤에 회원 번호 순으로 둔다.
 *
 * @param members 섬 멤버 (순서대로)
 * @param participants 회의 탁자 곁에 있는 사람들 (나 포함)
 */
export function orderParticipants(
  members: readonly { userId: number }[],
  participants: readonly number[],
): number[] {
  const rank = new Map(members.map((member, index) => [member.userId, index]))
  const rankOf = (userId: number) => rank.get(userId) ?? members.length
  return [...participants].sort((a, b) => rankOf(a) - rankOf(b) || a - b)
}

/** 회의 구도에서 한 사람이 설 자리 (땅 위 x·z)와 바라볼 방향. */
export type MeetingSeat = { x: number; z: number; rotY: number }

/**
 * 회의 구도에서 그 사람이 설 방석 (specs/world.md "회의 구도").
 *
 * - 발표자는 발표자 방석(탁자 북쪽)에 선다.
 * - 나머지는 **섬 멤버 순서로 고정된** 방석에 선다: 섬장 다음 사람이 첫 자리, 그다음 사람이 둘째 자리. 지금 누가 와 있는지와
 *   상관없이 사람마다 자리가 정해져 있어서, 사람이 오가도 남은 사람은 움직이지 않고 둘이 같은 자리를 고르지도 않는다.
 *   섬장은 탁자에 있으면 늘 발표자라 참여자 자리가 없다.
 * - 모두 탁자 가운데를 바라본다: 발표자는 참여자 쪽을, 참여자는 발표자 쪽을 본다.
 *
 * @returns 멤버 목록에 없는 사람(목록을 받기 전, 방금 들어온 섬원)은 자리를 모르므로 null. 서 있던 자리에 그대로 둔다
 */
export function seatFor(
  members: readonly { userId: number }[],
  presenterId: number,
  userId: number,
): MeetingSeat | null {
  const index = members.findIndex((member) => member.userId === userId)
  const point =
    userId === presenterId
      ? MEETING_PRESENTER_SEAT
      : index >= 1
        ? MEETING_AUDIENCE_SEATS[(index - 1) % MEETING_AUDIENCE_SEATS.length]
        : undefined
  if (!point) return null
  return {
    x: point.x,
    z: point.z,
    rotY: facingToward(MEETING_TABLE.x - point.x, MEETING_TABLE.z - point.z),
  }
}

/** 내 화면이 회의 구도일 때의 참여자와 발표자. 회의 구도가 아니면 view가 null이다. */
type MeetingViewState = {
  view: { presenterId: number; participants: ReadonlySet<number> } | null
  /** 화면 오른쪽에 캘린더가 펴져 있는지. 카메라가 사람들을 남은 왼쪽으로 모은다 (camera/FollowCamera) */
  sideSpace: boolean
}

/**
 * 내 화면이 지금 회의 구도인지. 섬 화면(WorldPage)이 쓰고, 3D 장면 안의 카메라와 아바타가 읽는다 (장면 밖의 상태를 Canvas 안으로
 * 내려보내는 통로). 매 프레임 읽는 카메라는 getState()로, 사람마다 다르게 그리는 아바타는 useMeetingRole로 자기 것만 구독한다.
 */
export const useMeetingView = /* @__PURE__ */ create<MeetingViewState>(() => ({
  view: null,
  sideSpace: false,
}))

export function setMeetingView(view: MeetingViewState['view']): void {
  useMeetingView.setState({ view })
}

/** 화면 오른쪽에 캘린더가 펴져 있는지 알린다 (MeetingHud). */
export function setMeetingSideSpace(sideSpace: boolean): void {
  useMeetingView.setState({ sideSpace })
}

/** 회의 구도에서의 역할. 발표자의 영상은 크게, 참여자의 영상은 작게 띄운다. */
export type MeetingRole = 'presenter' | 'audience'

/**
 * 말풍선을 올릴 높이 (px). 발표자는 머리 위에 영상이 떠서 그 높이(avatar/AvatarVideo.module.css의 너비 × 3/4 + 테두리)만큼 올리고,
 * 참여자는 영상이 몸 자리에 있어 올리지 않는다.
 */
export const MEETING_VIDEO_HEIGHT: Record<MeetingRole, number> = { presenter: 154, audience: 0 }

/** 내 화면이 회의 구도일 때 그 사람의 역할. 회의 구도가 아니거나 참여자가 아니면 null. */
export function useMeetingRole(userId: number | null): MeetingRole | null {
  return useMeetingView(({ view }) => {
    if (view === null || userId === null) return null
    if (view.presenterId === userId) return 'presenter'
    return view.participants.has(userId) ? 'audience' : null
  })
}
