/**
 * 내 아바타를 걸어가지 않고 한 자리에 세우는 요청 (회의 구도의 자리 잡기). 화면(WorldPage)이 요청하고, 내 아바타(MyAvatar)가 다음
 * 프레임에 꺼내 옮긴 뒤 그 자리를 한 번 보낸다. 아바타 위치는 MyAvatar만 바꾼다는 규칙을 지키려고 직접 옮기지 않고 맡긴다.
 */
export type Placement = { x: number; z: number; rotY: number }

let pending: Placement | null = null

/** 내 아바타를 이 자리에 세워 달라고 맡긴다. 아직 꺼내 가지 않은 앞 요청은 덮어쓴다. */
export function placeMyAvatar(placement: Placement): void {
  pending = placement
}

/** 맡겨 둔 자리를 꺼낸다 (한 번만). 없으면 null. */
export function takePlacement(): Placement | null {
  const placement = pending
  pending = null
  return placement
}
