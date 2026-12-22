import { useCallback, useEffect, useMemo, useState } from 'react'
import { useIsland } from '@/features/island'
import { placeMyAvatar } from './avatar/placement'
import { enterSensor, leaveSensor } from './interaction/interactionStore'
import { presenterOf, seatFor, useMeeting } from './meeting'
import { setMeetingView } from './meetingStore'

/** 섬 멤버 목록을 받기 전에 쓰는 빈 목록. 매 렌더 새 배열을 만들지 않게 하나를 둔다. */
const NO_MEMBERS: readonly { userId: number }[] = []

/**
 * 섬 화면의 회의 (specs/world.md "회의 구역", "회의 구도"). 섬 화면(WorldPage)이 한 번 부른다.
 *
 * 하는 일:
 * - 회의 구역(연설 단상 앞)에 누가 있는지 잰다 (useMeeting). 안내·`[F] 회의 시작`·회의 구도가 모두 이 값을 쓴다.
 * - 구역 안에 있는 동안 `[F] 회의 시작` 안내를 띄운다. 게시판·섬지기와 같은 센서 목록(interactionStore)에 회의 판정을 그대로 넣어서,
 *   "회의 중"이 뜬 사람만 회의를 시작한다 (다른 사람 화면에서도 그 사람이 참여자로 보이는 때와 같다).
 * - 회의 구도(on)를 켜고 끈다. 켜져 있는 동안 3D 장면(카메라, 아바타의 영상)에 발표자와 참여자를 알리고, 내 아바타를 내 방석에 세운다.
 *   발표자가 바뀌어 내 자리가 달라지면(섬장이 오면 앞의 발표자는 자기 자리로) 다시 세운다.
 *
 * @param islandId 지금 섬. 아직 모르면 null
 * @param myUserId 내 회원 번호. 내 정보를 받기 전이면 null
 */
export function useMeetingSession(islandId: number | null, myUserId: number | null) {
  const meeting = useMeeting()
  const [started, setStarted] = useState(false)
  // 회의 구도는 회의 구역 안에 있는 동안에만 유지한다. 그동안 아바타가 멈춰 있어 스스로 떠날 수는 없지만, 섬에서 빠지거나
  // (나감·내보내짐) 섬이 바뀌면 구역을 떠나게 된다. 그때 끄지 않으면 다른 섬 화면이 앞 섬의 회의 구도로 남는다.
  // 효과가 아니라 그리는 중에 바로잡는다 (앞 렌더의 값에 맞춰 상태를 고치는 React의 방식).
  if (started && !meeting.joined) setStarted(false)

  // 발표자와 자리는 섬 멤버 순서(섬장 먼저)로 정한다. 이름표(useMemberNames)·섬 관리 창과 같은 캐시라 요청이 늘지 않는다.
  const members = useIsland(islandId).data?.members ?? NO_MEMBERS
  const participants = useMemo(
    () => (myUserId === null ? meeting.others : [myUserId, ...meeting.others]),
    [myUserId, meeting.others],
  )
  const presenterId = presenterOf(members, participants)
  // 내 화면이 지금 회의 구도인지. 화면의 모든 곳이 이 값 하나를 본다.
  const on = started && meeting.joined && presenterId !== null

  useEffect(() => {
    if (!meeting.joined || on) return
    enterSensor('meeting')
    return () => leaveSensor('meeting')
  }, [meeting.joined, on])

  // 참여자가 바뀔 때 껐다 켜지 않게(영상이 떨어졌다 붙지 않게) 값만 바꾸고, 화면을 떠날 때 한 번 끈다.
  useEffect(() => {
    setMeetingView(
      on && presenterId !== null ? { presenterId, participants: new Set(participants) } : null,
    )
  }, [on, presenterId, participants])
  useEffect(() => () => setMeetingView(null), [])

  // 같은 자리는 늘 같은 객체라(meeting.ts) 자리가 바뀔 때만 다시 세운다. 끝냈다 다시 시작하면 null을 거쳐 다시 세운다.
  const seat =
    on && presenterId !== null && myUserId !== null ? seatFor(members, presenterId, myUserId) : null
  useEffect(() => {
    if (seat) placeMyAvatar(seat)
  }, [seat])

  return {
    /** 지금 회의 구역 안의 사람들 (회의 안내에 쓴다) */
    meeting,
    /** 내 화면이 회의 구도인지 */
    on,
    /** 회의를 시작할 수 있는지: 섬과 내 정보(누가 나인지)를 받은 뒤 */
    canStart: islandId !== null && myUserId !== null,
    start: useCallback(() => setStarted(true), []),
    end: useCallback(() => setStarted(false), []),
    /** 회의 참여자 수 (나 포함) */
    count: participants.length,
    presenterId,
  }
}
