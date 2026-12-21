import { create } from 'zustand'

/** 회의 구도에서의 역할. 발표자의 영상은 머리 위에 크게, 참여자의 영상은 몸 자리에 작게 띄운다. */
export type MeetingRole = 'presenter' | 'audience'

interface MeetingState {
  /** 내 화면이 회의 구도일 때의 발표자와 참여자 (나 포함). 회의 구도가 아니면 null */
  view: { presenterId: number; participants: ReadonlySet<number> } | null
  /**
   * 화면 가로 중 사람들이 쓸 수 있는 왼쪽의 비율 (0~1). 오른쪽 위에 캘린더가 펴져 있으면 그 왼쪽 끝까지이고, 아니면 1이다.
   * 카메라가 사람들을 이 안에 모은다 (camera/FollowCamera).
   */
  usableWidth: number
}

/**
 * 내 화면의 회의 구도 상태 (specs/world.md "회의 구도"). 장면 밖(섬 화면, 회의 줄)이 쓰고 3D 장면 안(카메라, 아바타)이 읽는다:
 * 장면 밖의 상태를 Canvas 안으로 내려보내는 통로다. 매 프레임 읽는 카메라는 getState()로, 사람마다 다르게 그리는 아바타는
 * useMeetingRole로 자기 것만 구독한다.
 */
export const useMeetingStore = /* @__PURE__ */ create<MeetingState>(() => ({
  view: null,
  usableWidth: 1,
}))

/** 회의 구도를 켜거나(발표자와 참여자) 끈다(null). 섬 화면이 부른다 (useMeetingSession). */
export function setMeetingView(view: MeetingState['view']): void {
  useMeetingStore.setState({ view })
}

/** 사람들이 쓸 수 있는 화면 왼쪽의 비율을 알린다. 회의 줄이 캘린더를 펴고 접거나 창 크기가 바뀔 때 부른다 (MeetingHud). */
export function setMeetingUsableWidth(usableWidth: number): void {
  useMeetingStore.setState({ usableWidth })
}

/** 내 화면이 회의 구도일 때 그 사람의 역할. 회의 구도가 아니거나 참여자가 아니면 null. */
export function useMeetingRole(userId: number | null): MeetingRole | null {
  return useMeetingStore(({ view }) => {
    if (view === null || userId === null) return null
    if (view.presenterId === userId) return 'presenter'
    return view.participants.has(userId) ? 'audience' : null
  })
}
