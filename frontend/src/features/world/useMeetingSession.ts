import { useCallback, useEffect } from 'react'
import { useIsland } from '@/features/island'
import { placeMyAvatar } from './avatar/placement'
import { enterSensor, leaveSensor } from './interaction/interactionStore'
import { seatFor, useInMeetingZone } from './meeting'
import { setMeetingView } from './meetingStore'
import { useRemoteStore } from './sync/remoteStore'
import { reportMyPose, resendMyPose } from './sync/reportMyPose'
import { sendMeeting, type MeetingAction } from './sync/sendMeeting'

/** 섬 멤버 목록을 받기 전에 쓰는 빈 목록. 매 렌더 새 배열을 만들지 않게 하나를 둔다. */
const NO_MEMBERS: readonly { userId: number; nickname: string }[] = []
const NO_ONE: readonly number[] = []

/**
 * 내 화면에서 본 회의의 단계.
 * - none: 열린 회의가 없다
 * - invited: 회의가 열렸는데 나는 아직 참석하지 않았다 (참석 알림)
 * - gathering: 참석했고, 연 사람이 진행하기를 기다린다 (대기 화면)
 * - running: 참석했고 회의가 진행 중이다 (회의 구도)
 */
export type MeetingStage = 'none' | 'invited' | 'gathering' | 'running'

/**
 * 섬 화면의 회의 (specs/world.md "회의 알림과 참석", "회의 구도"). 섬 화면(WorldPage)이 한 번 부른다.
 *
 * 회의의 상태(누가 열었고 누가 참석했는지, 모으는 중인지 진행 중인지, 누가 연설하는지)는 서버가 들고 있고, 화면은 받은 상태(remoteStore의 meeting)대로만
 * 그린다. 버튼은 요청을 보내기만 하고, 화면은 서버가 돌려준 상태가 오면 바뀐다.
 *
 * 하는 일:
 * - 내가 회의 구역(연설 단상 앞)에 서 있고 열린 회의가 없으면 `[F] 회의 시작`을 띄운다. 섬장이 아니어도 연다.
 * - 내가 참석해 있는 동안 내 아바타를 내 자리에 세운다 (모으는 중에도 세워서, 진행되면 모두 자리에 있다).
 *   발언권이 넘어가면 연설하게 된 사람은 단상으로, 연설하던 사람은 참여자 자리로 옮겨진다.
 * - 진행 중이고 내가 참석했으면 3D 장면(카메라, 발표자 머리 위 영상, 이름표)에 발표자와 참여자를 알려 회의 구도로 바꾼다.
 *
 * @param islandId 지금 섬. 아직 모르면 null
 * @param myUserId 내 회원 번호. 내 정보를 받기 전이면 null
 */
export function useMeetingSession(islandId: number | null, myUserId: number | null) {
  const server = useRemoteStore((state) => state.meeting)
  const inZone = useInMeetingZone()
  // 자리는 섬 멤버 목록으로 정한다. 이름표(useMemberNames)·섬 관리 창과 같은 캐시라 요청이 늘지 않는다.
  const members: readonly { userId: number; nickname: string }[] =
    useIsland(islandId).data?.members ?? NO_MEMBERS

  const hostId = server?.hostId ?? null
  const presenterId = server?.presenterId ?? null
  const attendees = server?.attendees ?? NO_ONE
  const floorRequests = server?.floorRequests ?? NO_ONE
  const attending = myUserId !== null && attendees.includes(myUserId)
  const stage: MeetingStage =
    server === null
      ? 'none'
      : !attending
        ? 'invited'
        : server.phase === 'GATHERING'
          ? 'gathering'
          : 'running'
  // 내 화면이 지금 회의 구도인지. 화면의 모든 곳이 이 값 하나를 본다.
  const on = stage === 'running'

  // 섬에 들어와 있으면 누구나 연다 (서버도 그렇게 받는다). 구역 안에 서야 열 수 있게 한 것은 화면의 규칙이다 (연설대에 가서 연다).
  const canStart = stage === 'none' && inZone && islandId !== null && myUserId !== null
  useEffect(() => {
    if (!canStart) return
    enterSensor('meeting')
    return () => leaveSensor('meeting')
  }, [canStart])

  // 참석자가 바뀔 때 껐다 켜지 않게(영상이 떨어졌다 붙지 않게) 값만 바꾸고, 화면을 떠날 때 한 번 끈다.
  useEffect(() => {
    setMeetingView(
      on && presenterId !== null ? { presenterId, participants: new Set(attendees) } : null,
    )
  }, [on, presenterId, attendees])
  useEffect(() => () => setMeetingView(null), [])

  // 같은 자리는 늘 같은 객체라(meeting.ts) 자리가 바뀔 때만 다시 세운다. 나갔다 다시 참석하면 null을 거쳐 다시 세운다.
  const seat =
    attending && hostId !== null && presenterId !== null && myUserId !== null
      ? seatFor(members, hostId, presenterId, myUserId)
      : null
  useEffect(() => {
    if (!seat) return
    placeMyAvatar(seat)
    // 숨긴 탭은 프레임이 멈춰서 돌아올 때까지 옮기지도 보내지도 않는다. 연설하던 사람이 다른 탭을 보는 사이 발언권이 넘어가면 다른
    // 사람 화면에서 둘이 단상에 겹쳐 서므로, 자리만 바로 보낸다. 내 아바타는 돌아온 뒤 위에서 맡긴 자리로 옮겨진다.
    if (!document.hidden) return
    resendMyPose()
    reportMyPose({ ...seat, animState: 'IDLE' })
  }, [seat])

  const send = useCallback(
    (action: MeetingAction, userId?: number) =>
      islandId !== null && sendMeeting(islandId, action, userId),
    [islandId],
  )

  return {
    stage,
    /** 내 화면이 회의 구도인지 (stage가 running) */
    on,
    /** 열린 회의가 진행 중인지 (모으는 중이 아님). 내가 참석했는지와 상관없다 */
    inProgress: server?.phase === 'RUNNING',
    /** 내가 참석해 있는지 (대기 화면이나 회의 구도). 그동안 아바타는 자리에 서 있고 걷지 않는다 */
    attending,
    /** 내가 회의를 연 사람인지. 진행과 끝내기는 연 사람만 한다 */
    isHost: hostId !== null && hostId === myUserId,
    /** `[F] 회의 시작`과 회의 안내의 [회의 시작]을 띄울지: 내가 구역 안에 있고 열린 회의가 없을 때 */
    canStart,
    hostId,
    /** 지금 연설하는 사람 (처음에는 연 사람). 회의가 없으면 null */
    presenterId,
    /** 내가 지금 연설하는 사람인지. 발언권 요청에 답하는 것은 이 사람만 한다 */
    isPresenter: presenterId !== null && presenterId === myUserId,
    /** 발언권을 요청하고 기다리는 사람들 (요청한 순서) */
    floorRequests,
    /** 내가 발언권을 요청하고 기다리는 중인지 */
    floorRequested: myUserId !== null && floorRequests.includes(myUserId),
    /** 참석한 사람들 (연 사람 포함, 참석한 순서). 회의가 없으면 빈 목록 */
    attendees,
    members,
    start: useCallback(() => send('START'), [send]),
    join: useCallback(() => send('JOIN'), [send]),
    leave: useCallback(() => send('LEAVE'), [send]),
    proceed: useCallback(() => send('PROCEED'), [send]),
    end: useCallback(() => send('END'), [send]),
    requestFloor: useCallback(() => send('REQUEST_FLOOR'), [send]),
    /** 보냈으면 true (연결이 끊겨 있으면 false) */
    cancelFloor: useCallback(() => send('CANCEL_FLOOR'), [send]),
    acceptFloor: useCallback((userId: number) => send('ACCEPT_FLOOR', userId), [send]),
    declineFloor: useCallback((userId: number) => send('DECLINE_FLOOR', userId), [send]),
    returnFloor: useCallback(() => send('RETURN_FLOOR'), [send]),
  }
}
