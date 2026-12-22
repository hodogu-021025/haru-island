import { create } from 'zustand'

/** 다가가서 [F]로 여는 것. calendar: 캘린더 게시판, keeper: AI 섬지기, meeting: 연설 단상의 회의. 텐트 같은 센서가 붙으면 여기에 늘린다. */
export type InteractionId = 'calendar' | 'keeper' | 'meeting'

interface InteractionState {
  /** 안내를 띄울 센서: 들어가 있는 센서 중 가장 나중에 들어간 것. 없으면 null. 화면이 `[F] …` 안내를 띄우는 데 쓴다. */
  nearby: InteractionId | null
}

/**
 * 지금 들어가 있는 센서들, 들어간 순서대로. 섬지기처럼 움직이는 센서는 게시판 센서와 겹칠 수 있어서 하나만 기억하면 안 된다:
 * 게시판 앞에 서 있는데 섬지기가 지나가면 섬지기 안내로 바뀌고, 섬지기가 떠나면 다시 게시판 안내로 돌아와야 한다.
 */
let inside: InteractionId[] = []

function showLatest() {
  const latest = inside.at(-1) ?? null
  if (useInteractionStore.getState().nearby !== latest)
    useInteractionStore.setState({ nearby: latest })
}

/**
 * 센서 상태. 센서(ProximitySensor)는 들어가고 나올 때만 쓰고 매 프레임 쓰지 않는다 (CONVENTIONS: useFrame에서 set을 부르면
 * 초당 60번 다시 그린다).
 */
export const useInteractionStore = /* @__PURE__ */ create<InteractionState>(() => ({
  nearby: null,
}))

/** 센서에 들어갔다. 이미 다른 센서에 들어가 있으면 나중에 들어간 쪽을 띄운다. */
export function enterSensor(id: InteractionId): void {
  inside = [...inside.filter((entered) => entered !== id), id]
  showLatest()
}

/** 센서에서 나왔다. 아직 다른 센서에 들어가 있으면 그 안내로 돌아간다. */
export function leaveSensor(id: InteractionId): void {
  inside = inside.filter((entered) => entered !== id)
  showLatest()
}
