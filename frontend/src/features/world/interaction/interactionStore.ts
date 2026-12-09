import { create } from 'zustand'

/** 다가가서 [F]로 여는 것. 섬지기(AI)·텐트 같은 센서가 붙으면 여기에 늘린다. */
export type InteractionId = 'calendar'

interface InteractionState {
  /** 아바타가 지금 들어가 있는 센서. 없으면 null. 화면이 `[F] …` 안내를 띄우는 데 쓴다. */
  nearby: InteractionId | null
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
  if (useInteractionStore.getState().nearby !== id) useInteractionStore.setState({ nearby: id })
}

/** 센서에서 나왔다. 그사이 다른 센서에 들어갔으면 그대로 둔다. */
export function leaveSensor(id: InteractionId): void {
  if (useInteractionStore.getState().nearby === id) useInteractionStore.setState({ nearby: null })
}
