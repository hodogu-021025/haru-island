import { create } from 'zustand'

/** 회의 구도에서의 역할. 발표자는 카메라 영상을 머리 위에도 띄우고, 참여자는 이름표를 작게 그린다. */
export type MeetingRole = 'presenter' | 'audience'

interface MeetingState {
  /** 내 화면이 회의 구도일 때의 발표자와 참여자 (나 포함). 회의 구도가 아니면 null */
  view: { presenterId: number; participants: ReadonlySet<number> } | null
  /** 왼쪽의 참석자 칸이 차지한 오른쪽 끝 (화면 가로에 대한 비율, 0~1). 칸이 왼쪽에 서 있지 않으면 0 */
  tilesEdge: number
  /** 오른쪽 위에 펴진 캘린더의 왼쪽 끝 (화면 가로에 대한 비율, 0~1). 펴져 있지 않으면 1 */
  calendarEdge: number
}

/** 캘린더 왼쪽에 남는 너비가 화면의 이 비율보다 작으면 캘린더를 피하지 않는다 (좁은 화면의 캘린더는 화면 폭을 다 쓴다). */
const MIN_BESIDE_CALENDAR = 0.35
/**
 * 칸과 캘린더 사이가 이 비율보다 좁으면 사람들이 쓸 자리를 이만큼으로 본다. 다 피하면 사람들이 너무 작아져서, 가운데(발표자와 연설대)만
 * 그 사이에 두고 바깥 참여자는 칸이나 캘린더에 조금 가리게 둔다. 누가 있는지는 칸으로 보인다.
 */
const MIN_PEOPLE_WIDTH = 0.45

/**
 * 내 화면의 회의 구도 상태 (specs/world.md "회의 구도"). 장면 밖(섬 화면, 회의 줄)이 쓰고 3D 장면 안(카메라, 아바타)이 읽는다:
 * 장면 밖의 상태를 Canvas 안으로 내려보내는 통로다. 매 프레임 읽는 카메라는 getState()로, 사람마다 다르게 그리는 아바타는
 * useMeetingRole로 자기 것만 구독한다.
 */
export const useMeetingStore = /* @__PURE__ */ create<MeetingState>(() => ({
  view: null,
  tilesEdge: 0,
  calendarEdge: 1,
}))

/** 회의 구도를 켜거나(발표자와 참여자) 끈다(null). 섬 화면이 부른다 (useMeetingSession). */
export function setMeetingView(view: MeetingState['view']): void {
  useMeetingStore.setState({ view })
}

/** 참석자 칸이 차지한 자리를 알린다. 사람 수나 창 크기가 바뀔 때 부른다 (MeetingTiles). */
export function setMeetingTilesEdge(tilesEdge: number): void {
  useMeetingStore.setState({ tilesEdge })
}

/** 캘린더가 차지한 자리를 알린다. 캘린더를 펴고 접거나 창 크기가 바뀔 때 부른다 (MeetingHud). */
export function setMeetingCalendarEdge(calendarEdge: number): void {
  useMeetingStore.setState({ calendarEdge })
}

/**
 * 화면 가로 중 3D의 사람들이 쓸 자리 (왼쪽 끝과 오른쪽 끝, 0~1). 카메라가 사람들을 이 안에 모은다 (camera/FollowCamera).
 * 왼쪽의 참석자 칸과 오른쪽의 캘린더 사이이고, 그 사이가 좁으면 가운데는 그대로 두고 MIN_PEOPLE_WIDTH까지 넓힌다.
 */
export function peopleArea(
  tilesEdge: number,
  calendarEdge: number,
): { left: number; right: number } {
  const right = calendarEdge >= MIN_BESIDE_CALENDAR ? calendarEdge : 1
  const widen = Math.max(MIN_PEOPLE_WIDTH - (right - tilesEdge), 0) / 2
  return { left: tilesEdge - widen, right: right + widen }
}

/** 내 화면이 회의 구도일 때 그 사람의 역할. 회의 구도가 아니거나 참여자가 아니면 null. */
export function useMeetingRole(userId: number | null): MeetingRole | null {
  return useMeetingStore(({ view }) => {
    if (view === null || userId === null) return null
    if (view.presenterId === userId) return 'presenter'
    return view.participants.has(userId) ? 'audience' : null
  })
}
