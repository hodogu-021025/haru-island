import { publish } from '@/shared/ws'
import type { AnimState } from '../avatar/useCharacter'

/** 움직이는 동안 보내는 간격 (초당 10번, specs/world.md). */
export const SEND_INTERVAL_MS = 100

export type MyPose = { x: number; z: number; rotY: number; animState: AnimState }

/** 좌표를 보낼 섬. 스냅샷을 받아 섬에 들어간 뒤에만 있다. 서버는 들어가 있지 않은 섬의 이동을 버린다. */
let islandId: number | null = null
/** 마지막으로 보낸 동작. null이면 아직 보내지 않았다 (들어가자마자 지금 자리를 한 번 보낸다). */
let lastAnimState: AnimState | null = null
let lastSentAt = 0

/**
 * 보낼 때마다 1씩 는다. 페이지를 연 시각(ms)에서 시작한다.
 *
 * 받는 쪽은 마지막 seq보다 클 때만 좌표를 바꾼다. 0부터 세면 새로고침했을 때 앞의 값보다 작아져서, 5초 안에 다시 들어오면
 * (서버는 그대로 섬에 있는 것으로 둠) 다른 사람 화면에서 내 아바타가 한동안 멈춘다. 시각에서 시작하면 항상 앞의 값보다 크다
 * (초당 10번이라 1ms에 1씩 느는 시계를 넘지 않는다). 다시 연결해도 되돌리지 않는다.
 */
let seq = Date.now()

/**
 * 내 아바타의 지금 위치를 알린다. 내 아바타가 매 프레임 부른다 (specs/world.md 보내는 쪽).
 *
 * - 움직이는 동안은 100ms마다 보낸다.
 * - 동작이 바뀌면(멈춘 순간 포함) 간격과 상관없이 바로 보낸다.
 * - 멈춰 있는 동안은 보내지 않는다.
 * - 섬에 들어가기 전이나 연결이 없을 때는 보내지 않는다. 다시 들어가면 지금 자리를 한 번 보낸다.
 *
 * animState는 화면이 쓰는 값(실제로 움직였는지)을 그대로 받는다. 따로 판단하면 화면과 보내는 값이 어긋난다.
 */
export function reportMyPose(pose: MyPose, now = performance.now()): void {
  if (islandId === null) return
  const changed = pose.animState !== lastAnimState
  if (!changed && (pose.animState === 'IDLE' || now - lastSentAt < SEND_INTERVAL_MS)) return
  seq += 1
  const sent = publish(`/app/island/${islandId}/move`, { seq, ...pose })
  // 연결이 없어 보내지 못했으면 동작을 기억하지 않는다. 멈춘 순간을 놓쳐도 다시 들어갈 때 지금 자리를 보낸다.
  if (!sent) return
  lastAnimState = pose.animState
  lastSentAt = now
}

/** 내 아바타를 옮겼다 (섬에 들어와 처음 자리로). 멈춰 있어도 다음 프레임에 지금 자리를 한 번 보낸다. */
export function resendMyPose(): void {
  lastAnimState = null
}

/** 섬에 들어갔다 (스냅샷을 받음). 다음 프레임에 지금 자리를 한 번 보낸다. null이면 섬을 떠나 보내지 않는다. */
export function setReportIsland(next: number | null): void {
  islandId = next
  lastAnimState = null
}
