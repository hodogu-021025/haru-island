import { create } from 'zustand'
import type { AnimState } from '../avatar/useCharacter'
import { toAvatarLook, type AvatarLook } from '../avatar/lookStore'
import type { MoveMessage, PresenceMessage, SnapshotMessage } from './messages'

/** 다른 사람 한 명의 목표 좌표. 그리는 쪽이 매 프레임 이 값으로 보간한다. */
export type RemotePose = {
  x: number
  z: number
  rotY: number
  animState: AnimState
  /** 마지막으로 받은 이동의 seq. 이보다 작거나 같은 이동은 늦게 온 옛 위치라 버린다. 아직 움직이지 않았으면 -1 */
  seq: number
  /** 받은 시각 (performance.now()). 1초 넘게 새 이동이 없으면 보간하지 않고 바로 맞추는 데 쓴다 */
  receivedAt: number
}

type RemoteState = {
  /** 화면에 있는 다른 사람들. JOIN·LEAVE·스냅샷 때만 바뀐다. 컴포넌트는 이것만 구독한다 */
  userIds: number[]
  /** userId → 목표 좌표. 이동 메시지마다 바뀐다. 구독하지 말고 useFrame에서 getState()로 읽는다 */
  poses: Record<number, RemotePose>
  /** userId → 캐릭터와 펫. JOIN·LOOK·스냅샷 때 바뀐다 */
  looks: Record<number, AvatarLook>
  /**
   * 그 섬의 테마 (스냅샷·THEME 때 바뀐다). 아직 스냅샷을 받지 않았으면 null이다: 그때 화면은 섬 목록의 테마를 쓴다.
   * 섬 번호와 함께 둬서, 섬을 옮긴 직후(스토어를 비우기 전 한 프레임) 앞 섬의 테마를 새 섬에 칠하지 않게 한다.
   */
  theme: { islandId: number; name: string | null } | null
  /**
   * 스냅샷을 받아 들어가 있는 섬. 스냅샷 전이거나 섬을 떠났으면 null이다. 다시 연결하는 동안(새 스냅샷을 기다리는 동안)에는
   * 그대로 둔다: 그 사이 화면의 사람들을 그대로 두는 것과 같다. 서버가 지금 들어가 있는 섬의 일만 받아 주는 기능(음성·화상 토큰 등)이 이 값을 쓴다.
   */
  enteredIslandId: number | null
}

const EMPTY: RemoteState = { userIds: [], poses: {}, looks: {}, theme: null, enteredIslandId: null }

/**
 * 같은 섬에 있는 다른 사람들 (specs/world.md 받는 쪽, 입장·퇴장과 좌표 정리). 쓰기는 world/sync만 하고, 그리는 쪽은 읽기만 한다.
 * 나는 넣지 않는다.
 *
 * 예: const userIds = useRemoteStore((s) => s.userIds)
 *     useFrame(() => { const pose = useRemoteStore.getState().poses[userId] })
 */
export const useRemoteStore = create<RemoteState>(() => EMPTY)

/** 스냅샷을 기다리는 동안 모아 두는 메시지 수의 끝. 몇 초 사이라 넘지 않지만 스냅샷이 끝내 오지 않을 때 메모리가 늘지 않게 한다. */
const MAX_PENDING = 500

type Pending =
  { kind: 'presence'; message: PresenceMessage } | { kind: 'move'; message: MoveMessage }

/** 지금 들어가려는 섬과 나. 화면 상태가 아니라서 스토어 밖에 둔다. */
let current: { islandId: number; myUserId: number } | null = null
/** 이번 입장의 스냅샷을 받았는지. 받기 전에 온 알림과 이동은 pending에 모은다. */
let ready = false
let pending: Pending[] = []

function defaultPose(): RemotePose {
  // 들어온 뒤 아직 좌표를 보내지 않은 사람(seq -1)의 자리 표시. 어디 있는지 몰라 화면은 그리지 않고(RemoteAvatars),
  // 회의 판정(meeting.ts)에도 세지 않는다. 섬 가운데(0, 0)에는 회의 탁자가 있다.
  return { x: 0, z: 0, rotY: 0, animState: 'IDLE', seq: -1, receivedAt: performance.now() }
}

/** 이 섬에 새로 들어간다. 다른 섬에 있던 사람들은 바로 지운다. */
export function startIsland(islandId: number, myUserId: number): void {
  current = { islandId, myUserId }
  ready = false
  pending = []
  useRemoteStore.setState(EMPTY)
}

/** 섬을 떠났다 (화면이 사라짐). 모두 지운다. */
export function leaveIsland(): void {
  current = null
  ready = false
  pending = []
  useRemoteStore.setState(EMPTY)
}

/**
 * 입장을 (다시) 보냈다. 새 스냅샷이 올 때까지 알림과 이동을 모아 둔다. 그동안 화면의 사람들은 그대로 둔다 (다시 연결할 때 깜빡이지 않게).
 */
export function awaitSnapshot(): void {
  ready = false
  pending = []
}

/** 이번 입장의 스냅샷을 받았는지. 받지 못했으면 입장을 한 번 더 보낸다. */
export function hasSnapshot(): boolean {
  return ready
}

/**
 * 스냅샷으로 목록을 통째로 바꾼 뒤, 그 전에 모아 둔 알림과 이동을 받은 순서대로 적용한다. JOIN·LEAVE는 두 번 적용해도 결과가 같아서
 * 스냅샷에 이미 들어간 것을 다시 적용해도 된다. 다른 섬의 스냅샷(섬을 바꾸기 전에 보낸 입장의 답)이면 버린다.
 */
export function applySnapshot(snapshot: SnapshotMessage): void {
  if (!current || snapshot.islandId !== current.islandId) return
  const now = performance.now()
  const next: RemoteState = {
    userIds: [],
    poses: {},
    looks: {},
    theme: { islandId: current.islandId, name: snapshot.theme },
    enteredIslandId: current.islandId,
  }
  for (const user of snapshot.users) {
    if (user.userId === current.myUserId) continue
    next.userIds.push(user.userId)
    next.poses[user.userId] = user.pose ? { ...user.pose, receivedAt: now } : defaultPose()
    next.looks[user.userId] = toAvatarLook(user.avatar)
  }
  useRemoteStore.setState(next)
  ready = true
  const queued = pending
  pending = []
  for (const item of queued) {
    if (item.kind === 'presence') applyPresence(item.message)
    else applyMove(item.message)
  }
}

/**
 * JOIN·LEAVE·LOOK·THEME. 스냅샷 전이면 모아 둔다: 스냅샷 전에 온 THEME도 스냅샷 뒤에 적용해서, 입장하는 사이 바뀐 테마가 스냅샷의 옛
 * 값으로 덮이지 않는다. 목록에 없는 사람의 LOOK은 버린다.
 */
export function applyPresence(message: PresenceMessage): void {
  if (!current) return
  if (message.type !== 'THEME' && message.userId === current.myUserId) return
  if (!ready) {
    queue({ kind: 'presence', message })
    return
  }
  if (message.type === 'THEME') {
    useRemoteStore.setState({ theme: { islandId: current.islandId, name: message.theme } })
    return
  }
  const { userId } = message
  useRemoteStore.setState((state) => {
    const present = userId in state.poses
    switch (message.type) {
      case 'JOIN':
        return {
          userIds: present ? state.userIds : [...state.userIds, userId],
          poses: present ? state.poses : { ...state.poses, [userId]: defaultPose() },
          looks: { ...state.looks, [userId]: toAvatarLook(message.avatar) },
        }
      case 'LOOK':
        return present
          ? { looks: { ...state.looks, [userId]: toAvatarLook(message.avatar) } }
          : state
      case 'LEAVE': {
        if (!present) return state
        const poses = { ...state.poses }
        const looks = { ...state.looks }
        delete poses[userId]
        delete looks[userId]
        return { userIds: state.userIds.filter((id) => id !== userId), poses, looks }
      }
    }
  })
}

/** 이동. seq가 마지막 값보다 클 때만 목표 좌표를 바꾼다. 목록에 없는 사람(아직 JOIN 전이거나 이미 LEAVE)의 이동은 버린다. */
export function applyMove(message: MoveMessage): void {
  if (!current || message.userId === current.myUserId) return
  if (!ready) {
    queue({ kind: 'move', message })
    return
  }
  const { userId, seq, x, z, rotY, animState } = message
  const before = useRemoteStore.getState().poses[userId]
  if (!before || seq <= before.seq) return
  useRemoteStore.setState((state) => ({
    poses: {
      ...state.poses,
      [userId]: { seq, x, z, rotY, animState, receivedAt: performance.now() },
    },
  }))
}

function queue(item: Pending): void {
  if (pending.length < MAX_PENDING) pending.push(item)
}
