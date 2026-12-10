import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef } from 'react'
import { islandKeys } from '@/features/island'
import { subscribe, useStompStatus } from '@/shared/ws'

/** 나에게만 오는 알림 큐 (specs/island.md 초대 알림, specs/world.md 섬 접근 끊기). */
export const NOTIFICATION_QUEUE = '/user/queue/notifications'

/** 이 화면이 아는 알림. 서버는 다른 type을 더 보낼 수 있다. */
export type Notification =
  | { type: 'ISLAND_INVITE'; islandId: number }
  | { type: 'ISLAND_REMOVED'; islandId: number; reason: 'LEFT' | 'KICKED' | 'ISLAND_DELETED' }

const REMOVED_REASONS = ['LEFT', 'KICKED', 'ISLAND_DELETED'] as const

/** 서버가 보낸 JSON에서 아는 알림만 꺼낸다. 모르는 type이나 모양이 틀린 것은 null (버린다). */
export function parseNotification(body: unknown): Notification | null {
  if (typeof body !== 'object' || body === null) return null
  const fields = body as Record<string, unknown>
  if (typeof fields.islandId !== 'number') return null
  if (fields.type === 'ISLAND_INVITE') {
    return { type: 'ISLAND_INVITE', islandId: fields.islandId }
  }
  if (fields.type === 'ISLAND_REMOVED') {
    const reason = REMOVED_REASONS.find((value) => value === fields.reason)
    return reason ? { type: 'ISLAND_REMOVED', islandId: fields.islandId, reason } : null
  }
  return null
}

/**
 * 나에게 오는 알림을 받아 섬 화면들의 서버 데이터를 다시 불러온다. 로그인한 화면(섬 화면)에 하나 붙인다.
 *
 * - ISLAND_INVITE(초대가 옴): 받은 초대 목록을 다시 불러온다. 열려 있는 섬 관리 창에 바로 보인다.
 * - ISLAND_REMOVED(다른 섬에 있거나 접속만 한 채 섬에서 빠짐): 섬 관련 쿼리를 모두 다시 불러온다 (내 섬 목록·상세·관리 창).
 *   그 섬에 들어가 있었으면 이 알림 대신 연결이 4006으로 닫히고 useIslandSync가 처리한다.
 * - 모르는 type은 에러 없이 무시한다. 서버가 알림 종류를 먼저 늘려도 화면이 깨지지 않게 (specs/world.md).
 *
 * 받은 값은 들고 있지 않고 TanStack Query 캐시만 다시 불러온다 (CONVENTIONS "WebSocket으로 받은 서버 데이터는 Query 캐시에").
 * 구독은 다시 연결되어도 이어진다. 끊긴 동안 온 알림은 놓치므로, **다시 연결되면** 섬 관련 쿼리를 모두 다시 불러온다. 그사이 초대를
 * 받았거나 다른 섬에서 빠졌어도 받은 초대·[섬 이동]이 낡은 채 남지 않는다. 처음 연결 때는 화면이 막 불러왔으므로 부르지 않는다.
 * 로그아웃(stopStomp)하면 연결 관리가 구독을 모두 지우므로, 연결이 다시 시작되면(idle을 벗어나면) 다시 구독한다.
 */
export function useNotifications(): void {
  const queryClient = useQueryClient()
  const started = useStompStatus((state) => state.status !== 'idle')
  // 연결된 동안만 값이 있다 (끊기면 0). 연결이 새로 맺어질 때마다 바뀐다.
  const connectionId = useStompStatus((state) =>
    state.status === 'connected' ? state.connectionId : 0,
  )
  // 마지막으로 맺어졌던 연결. 0이면 이 화면에서 아직 연결된 적이 없다.
  const lastConnectionRef = useRef(0)

  useEffect(() => {
    if (connectionId === 0) return
    const reconnected =
      lastConnectionRef.current !== 0 && lastConnectionRef.current !== connectionId
    lastConnectionRef.current = connectionId
    if (reconnected) void queryClient.invalidateQueries({ queryKey: islandKeys.all })
  }, [connectionId, queryClient])

  useEffect(() => {
    if (!started) return
    return subscribe(NOTIFICATION_QUEUE, (body) => {
      const notification = parseNotification(body)
      if (notification === null) return
      const queryKey =
        notification.type === 'ISLAND_INVITE' ? islandKeys.received() : islandKeys.all
      void queryClient.invalidateQueries({ queryKey })
    })
  }, [started, queryClient])
}
