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

/**
 * 섬 입장 스냅샷 (`/user/queue/island/snapshot`). users에는 나도 있다.
 * theme은 그 섬의 테마 이름(상점 테마 코드, 예: 'sunset'), null이면 기본 테마.
 * serverTime은 섬지기 위치 계산용 서버 시각(없으면 null).
 * meeting은 그 섬 회의의 현재 상태(없거나 모양이 다르면 null).
 */
export type SnapshotMessage = {
  islandId: number
  users: SnapshotUser[]
  theme: string | null
  serverTime: string | null
  meeting: MeetingMessage | null
}

/** 지금 열려 있는 섬 회의 (specs/world.md "회의 알림과 참석"). */
export type ServerMeeting = {
  /** 회의를 연 사람 (섬장이 아닐 수 있다) */
  hostId: number
  /** 지금 연설하는 사람(발표자). 처음에는 연 사람이고, 발언권을 넘기면 바뀐다 */
  presenterId: number
  /** GATHERING: 사람을 모으는 중(대기 화면), RUNNING: 진행 중(회의 구도) */
  phase: 'GATHERING' | 'RUNNING'
  /** 참석한 사람들 (연 사람 포함, 참석한 순서) */
  attendees: number[]
  /** 발언권을 요청하고 기다리는 사람들 (요청한 순서) */
  floorRequests: number[]
}

/**
 * 섬 회의의 현재 상태 (`/topic/island/{islandId}/meeting`, 스냅샷의 meeting). 바뀐 부분이 아니라 늘 상태 전체가 온다.
 * seq는 서버가 회의 상태를 바꿀 때마다 커지는 번호라, 받은 것 중 가장 큰 것만 쓴다. meeting이 null이면 회의가 없다.
 */
export type MeetingMessage = { seq: number; meeting: ServerMeeting | null }

/** 접속자 알림 (`/topic/island/{islandId}/presence`). */
export type PresenceMessage =
  | { type: 'JOIN'; userId: number; avatar: ServerLook }
  | { type: 'LEAVE'; userId: number }
  | { type: 'LOOK'; userId: number; avatar: ServerLook }
  /** 섬장이 섬 테마를 바꿈. 사람과 상관없어서 userId가 없다. theme이 null이면 기본 테마 */
  | { type: 'THEME'; theme: string | null }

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

/** 테마 이름. 문자열이 아니면(null, 빠짐) 기본 테마로 본다. */
function toTheme(value: unknown): string | null {
  return typeof value === 'string' ? value : null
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
  return {
    islandId: body.islandId,
    users,
    theme: toTheme(body.theme),
    serverTime,
    meeting: parseMeeting(body.meeting),
  }
}

/** 회의 상태. 모양이 다르면 null (회의가 없는 것과 다르다: 그때는 seq가 있고 meeting만 null이다). */
export function parseMeeting(body: unknown): MeetingMessage | null {
  if (!isFields(body) || !isNumber(body.seq)) return null
  const { meeting } = body
  if (meeting === null) return { seq: body.seq, meeting: null }
  if (!isFields(meeting) || !isNumber(meeting.hostId) || !Array.isArray(meeting.attendees))
    return null
  if (meeting.phase !== 'GATHERING' && meeting.phase !== 'RUNNING') return null
  return {
    seq: body.seq,
    meeting: {
      hostId: meeting.hostId,
      // 발언권이 생기기 전의 서버는 이 둘을 보내지 않는다 (배포 중 잠깐). 그때는 연 사람이 연설한다.
      presenterId: isNumber(meeting.presenterId) ? meeting.presenterId : meeting.hostId,
      phase: meeting.phase,
      attendees: meeting.attendees.filter(isNumber),
      floorRequests: Array.isArray(meeting.floorRequests)
        ? meeting.floorRequests.filter(isNumber)
        : [],
    },
  }
}

export function parsePresence(body: unknown): PresenceMessage | null {
  if (!isFields(body)) return null
  // THEME에는 userId가 없어서 userId 검사보다 먼저 본다.
  if (body.type === 'THEME') return { type: 'THEME', theme: toTheme(body.theme) }
  if (!isNumber(body.userId)) return null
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
