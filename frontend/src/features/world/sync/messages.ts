import type { AnimState } from '../avatar/useCharacter'

/**
 * 섬 실시간 메시지의 모양 (specs/world.md). 서버가 보낸 JSON은 unknown으로 오므로 여기서 확인하고 쓴다.
 * 모양이 다르면 null을 돌려주고 부르는 쪽은 그 메시지를 버린다.
 */

/** 서버가 보낸 생김새. 이 화면이 모르는 이름일 수 있어 그대로 두고, 스토어에 넣을 때 toAvatarLook으로 바꾼다. */
export type ServerLook = { character: string; pet: string | null }

/** 이동 메시지 (`/topic/island/{islandId}/move`). */
export type MoveMessage = {
  userId: number
  seq: number
  x: number
  z: number
  rotY: number
  animState: AnimState
}

/** 스냅샷의 한 사람. 들어온 뒤 아직 움직이지 않았으면 좌표가 모두 null이다. */
export type SnapshotUser = {
  userId: number
  pose: Omit<MoveMessage, 'userId'> | null
  avatar: ServerLook
}

/** 섬 입장 스냅샷 (`/user/queue/island/snapshot`). users에는 나도 있다. serverTime은 섬지기 위치 계산용 서버 시각(없으면 null). */
export type SnapshotMessage = { islandId: number; users: SnapshotUser[]; serverTime: string | null }

/** 접속자 알림 (`/topic/island/{islandId}/presence`). */
export type PresenceMessage =
  | { type: 'JOIN'; userId: number; avatar: ServerLook }
  | { type: 'LEAVE'; userId: number }
  | { type: 'LOOK'; userId: number; avatar: ServerLook }

type Fields = Record<string, unknown>

function isFields(value: unknown): value is Fields {
  return typeof value === 'object' && value !== null
}

function isNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value)
}

function isAnimState(value: unknown): value is AnimState {
  return value === 'IDLE' || value === 'WALK'
}

function toLook(value: unknown): ServerLook | null {
  if (!isFields(value) || typeof value.character !== 'string') return null
  if (value.pet !== null && typeof value.pet !== 'string') return null
  return { character: value.character, pet: value.pet }
}

/** userId를 뺀 좌표 부분. 하나라도 빠졌으면 null. */
function toPose(value: Fields): Omit<MoveMessage, 'userId'> | null {
  const { seq, x, z, rotY, animState } = value
  if (
    !isNumber(seq) ||
    !isNumber(x) ||
    !isNumber(z) ||
    !isNumber(rotY) ||
    !isAnimState(animState)
  ) {
    return null
  }
  return { seq, x, z, rotY, animState }
}

export function parseMove(body: unknown): MoveMessage | null {
  if (!isFields(body) || !isNumber(body.userId)) return null
  const pose = toPose(body)
  return pose && { userId: body.userId, ...pose }
}

export function parseSnapshot(body: unknown): SnapshotMessage | null {
  if (!isFields(body) || !isNumber(body.islandId) || !Array.isArray(body.users)) return null
  const users: SnapshotUser[] = []
  for (const user of body.users) {
    if (!isFields(user) || !isNumber(user.userId)) continue
    const avatar = toLook(user.avatar)
    if (!avatar) continue
    // 아직 움직이지 않은 사람은 좌표가 모두 null이다. 기본 위치에 그린다.
    users.push({ userId: user.userId, pose: toPose(user), avatar })
  }
  const serverTime = typeof body.serverTime === 'string' ? body.serverTime : null
  return { islandId: body.islandId, users, serverTime }
}

export function parsePresence(body: unknown): PresenceMessage | null {
  if (!isFields(body) || !isNumber(body.userId)) return null
  const { type, userId } = body
  if (type === 'LEAVE') return { type, userId }
  if (type !== 'JOIN' && type !== 'LOOK') return null
  const avatar = toLook(body.avatar)
  return avatar && { type, userId, avatar }
}

/** `/user/queue/errors`의 에러 코드. 모양이 다르면 null. */
export function parseErrorCode(body: unknown): string | null {
  return isFields(body) && typeof body.code === 'string' ? body.code : null
}
