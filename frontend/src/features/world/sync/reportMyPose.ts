import { publish } from '@/shared/ws'
import type { AnimState } from '../avatar/useCharacter'
import { wrapAngle } from '../movement'

/** 움직이는 동안 보내는 간격 (초당 10번, specs/world.md). */
export const SEND_INTERVAL_MS = 100

/**
 * 서 있는 채 방향만 돌 때, 마지막으로 보낸 방향과 이보다 많이 달라지면 보낸다 (라디안, 약 11°). 섬 가장자리에서 물 쪽으로 키를
 * 누르면 걷지 못하고 몸만 도는데, 멈춰 있다고 안 보내면 다른 사람 화면에서는 돌지 않은 채로 보인다. 조금 도는 것까지 보내지 않게
 * 문턱을 둔다.
 */
export const TURN_SEND_RAD = 0.2

/**
 * 한 프레임 사이 방향이 이보다 적게 바뀌면 돌기를 멈춘 것으로 본다 (라디안). 아바타는 목표 방향에 조금씩 다가가며 돌아서, 키를
 * 누르고 있으면 바뀌는 양이 0에 가까워질 뿐 0이 되지 않는다.
 */
const TURN_SETTLED_RAD = 0.001

/**
 * 돌기를 멈췄을 때 마지막으로 보낸 방향과 이보다 많이 다르면 한 번 더 보낸다 (라디안, 약 0.6°). 문턱(TURN_SEND_RAD)보다 적게 남은
 * 회전도 다른 사람 화면에 맞춘다. 걸을 때 멈춘 순간 IDLE을 바로 보내는 것과 같다.
 */
const TURN_FINAL_RAD = 0.01

export type MyPose = { x: number; z: number; rotY: number; animState: AnimState }

/** 좌표를 보낼 섬. 스냅샷을 받아 섬에 들어간 뒤에만 있다. 서버는 들어가 있지 않은 섬의 이동을 버린다. */
let islandId: number | null = null
/** 마지막으로 보낸 동작. null이면 아직 보내지 않았다 (들어가자마자 지금 자리를 한 번 보낸다). */
let lastAnimState: AnimState | null = null
let lastSentAt = 0
/** 마지막으로 보낸 방향 */
let lastRotY = 0
/** 직전 프레임의 방향. 돌기를 멈췄는지 볼 때 쓴다. null이면 아직 프레임이 없었다. */
let prevFrameRotY: number | null = null
/** 이 섬에서 마지막으로 알린 내 위치 (보냈는지와 상관없이 매 프레임). 섬에 들어가기 전이거나 아직 프레임이 없었으면 null */
let myPosition: { x: number; z: number } | null = null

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
 * - 멈춰 있는 동안은 보내지 않는다. 다만 방향만 TURN_SEND_RAD보다 많이 돌았으면 움직일 때처럼 100ms마다 보내고, 돌기를
 *   멈추면 마지막 방향을 한 번 더 보낸다.
 * - 섬에 들어가기 전이나 연결이 없을 때는 보내지 않는다. 다시 들어가면 지금 자리를 한 번 보낸다.
 *
 * animState는 화면이 쓰는 값(실제로 움직였는지)을 그대로 받는다. 따로 판단하면 화면과 보내는 값이 어긋난다.
 */
export function reportMyPose(pose: MyPose, now = performance.now()): void {
  const settled =
    prevFrameRotY !== null && angleBetween(pose.rotY, prevFrameRotY) < TURN_SETTLED_RAD
  prevFrameRotY = pose.rotY
  if (islandId === null) return
  myPosition = { x: pose.x, z: pose.z }
  const changed = pose.animState !== lastAnimState
  if (!changed) {
    if (now - lastSentAt < SEND_INTERVAL_MS) return
    if (pose.animState === 'IDLE' && !turnedSinceSent(pose.rotY, settled)) return
  }
  seq += 1
  const sent = publish(`/app/island/${islandId}/move`, { seq, ...pose })
  // 연결이 없어 보내지 못했으면 동작을 기억하지 않는다. 멈춘 순간을 놓쳐도 다시 들어갈 때 지금 자리를 보낸다.
  if (!sent) return
  lastAnimState = pose.animState
  lastSentAt = now
  lastRotY = pose.rotY
}

/**
 * 서 있는 동안 방향을 보낼지. 마지막으로 보낸 방향에서 문턱보다 많이 돌았거나, 돌기를 멈췄는데 아직 조금이라도 다르면 보낸다.
 */
function turnedSinceSent(rotY: number, settled: boolean): boolean {
  const diff = angleBetween(rotY, lastRotY)
  return diff > TURN_SEND_RAD || (settled && diff > TURN_FINAL_RAD)
}

/** 두 방향의 차이 (0~π). -π와 π 사이를 넘을 때도 짧은 쪽으로 잰다. */
function angleBetween(a: number, b: number): number {
  return Math.abs(wrapAngle(a - b))
}

/** 내 아바타를 옮겼다 (섬에 들어와 처음 자리로). 멈춰 있어도 다음 프레임에 지금 자리를 한 번 보낸다. */
export function resendMyPose(): void {
  lastAnimState = null
}

/** 섬에 들어갔다 (스냅샷을 받음). 다음 프레임에 지금 자리를 한 번 보낸다. null이면 섬을 떠나 보내지 않는다. */
export function setReportIsland(next: number | null): void {
  if (next !== islandId) myPosition = null
  islandId = next
  lastAnimState = null
}

/**
 * 들어가 있는 섬에서 마지막으로 알린 내 위치 (땅 위 x·z). 섬에 들어가기 전이거나, 들어간 뒤 아직 프레임이 없었으면 null.
 * 좌표를 보내지 못하는 동안(연결이 끊김)에도 매 프레임 바뀐다. 가까운 사람의 음성·화상을 고르는 데(useIslandVoice)와
 * 내가 회의 구역(연설 단상 앞)에 서 있는지 재는 데(meeting.ts의 useInMeetingZone) 쓴다.
 */
export function getMyPosition(): { x: number; z: number } | null {
  return myPosition
}
