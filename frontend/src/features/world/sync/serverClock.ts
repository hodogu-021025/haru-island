/**
 * 서버 시각. 섬 입장 스냅샷의 serverTime과 내 시계의 차이를 기억해 둔다 (specs/world.md 스냅샷, specs/ai.md 섬지기).
 * 섬지기처럼 모두에게 같은 자리에 보여야 하는 것을 시각으로 계산할 때 쓴다. 스냅샷을 받기 전(개발 화면 등)에는 내 시계 그대로다.
 *
 * 메시지가 오는 데 걸린 시간만큼(보통 0.1초 안팎) 늦게 잡히지만, 천천히 걷는 섬지기에는 몇 cm 차이라 보정하지 않는다.
 */
let offsetMs = 0

/** 스냅샷의 serverTime(ISO 8601)을 받았다. 모양이 틀리면 이전 차이를 그대로 둔다. */
export function syncServerClock(serverTime: string, receivedAt = Date.now()): void {
  const server = Date.parse(serverTime)
  if (Number.isFinite(server)) offsetMs = server - receivedAt
}

/** 지금 서버 시각 (ms). */
export function serverNow(): number {
  return Date.now() + offsetMs
}
