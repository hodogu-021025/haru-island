import { useEffect, useRef } from 'react'
import { stompAuth, useMe } from '@/features/auth'
import { clearStompNotice, publish, startStomp, subscribe, useStompStatus } from '@/shared/ws'
import { parseErrorCode, parseMove, parsePresence, parseSnapshot } from './messages'
import {
  applyMove,
  applyPresence,
  applySnapshot,
  awaitSnapshot,
  hasSnapshot,
  leaveIsland,
  startIsland,
} from './remoteStore'
import { setReportIsland } from './reportMyPose'

/** 입장을 보내고 이만큼 지나도 스냅샷이 없으면 한 번 더 보낸다 (specs/world.md 섬 입장 스냅샷). */
export const SNAPSHOT_RETRY_MS = 3_000

const SNAPSHOT_QUEUE = '/user/queue/island/snapshot'
const ERROR_QUEUE = '/user/queue/errors'

/**
 * 이 섬의 실시간 접속자와 좌표를 맞춘다 (specs/world.md, specs/island.md 섬 입장). 섬 화면에 하나만 붙인다.
 *
 * - 실시간 연결을 켠다 (이미 켜져 있으면 그대로). 끄는 것은 로그인 기능이 로그아웃 때 한다.
 * - 연결이 새로 맺어질 때마다(재연결, 만료 전 교체 포함) 섬 채널을 다시 구독하고 입장을 보낸다. 끊긴 사이의 변화는 스냅샷으로 메운다.
 *   섬에서 내보내져(4006) 다시 연결할 때는 연결 관리가 섬 채널 구독을 지우므로 여기서 다시 건다.
 * - 스냅샷을 3초 안에 받지 못하면 입장을 한 번 더 보낸다 (입장이 구독보다 먼저 처리되는 드문 경우).
 * - 이 섬에 들어갈 수 없게 되면(에러 큐의 NOT_ISLAND_MEMBER, 연결 알림 ISLAND_ACCESS_REVOKED) onAccessLost를 부른다.
 *   부르는 쪽은 내 섬 목록을 다시 받아 내 섬으로 옮긴다.
 *
 * @param islandId 들어갈 섬. null이면 아무 섬에도 들어가지 않는다 (섬 번호를 받는 중)
 */
export function useIslandSync(islandId: number | null, onAccessLost: () => void): void {
  const myUserId = useMe().data?.id ?? null
  // 연결된 동안만 값이 있다. 끊기면 0이 되어 구독을 내려놓고, 다시 연결되면 새 값으로 다시 건다.
  const connectionId = useStompStatus((state) =>
    state.status === 'connected' ? state.connectionId : 0,
  )
  const notice = useStompStatus((state) => state.notice)

  // 매 렌더 새 함수가 와도 구독을 다시 걸지 않게 최신 값만 기억한다.
  const onAccessLostRef = useRef(onAccessLost)
  useEffect(() => {
    onAccessLostRef.current = onAccessLost
  })

  // 들어갈 수 없게 된 섬. 화면이 다른 섬으로 옮기기 전에 다시 연결되어도 이 섬 채널을 구독하지 않는다.
  // 멤버가 아닌 섬 채널을 구독하면 서버가 연결을 닫고, 연결 관리는 NOT_ISLAND_MEMBER로 멈춰 다시 연결하지 않는다.
  const lostIslandRef = useRef<number | null>(null)
  const loseAccess = () => {
    lostIslandRef.current = islandId
    onAccessLostRef.current()
  }
  const loseAccessRef = useRef(loseAccess)
  useEffect(() => {
    loseAccessRef.current = loseAccess
  })

  useEffect(() => {
    startStomp(stompAuth)
  }, [])

  // 섬이 바뀌거나 화면이 사라지면 다른 사람 목록을 비우고 좌표를 보내지 않는다.
  useEffect(() => {
    lostIslandRef.current = null
    if (islandId === null || myUserId === null) return
    startIsland(islandId, myUserId)
    return () => {
      setReportIsland(null)
      leaveIsland()
    }
  }, [islandId, myUserId])

  useEffect(() => {
    if (islandId === null || myUserId === null || connectionId === 0) return
    if (lostIslandRef.current === islandId) return
    const offs = [
      subscribe(SNAPSHOT_QUEUE, (body) => {
        const snapshot = parseSnapshot(body)
        if (!snapshot || snapshot.islandId !== islandId) return
        applySnapshot(snapshot)
        setReportIsland(islandId)
      }),
      subscribe(ERROR_QUEUE, (body) => {
        if (parseErrorCode(body) === 'NOT_ISLAND_MEMBER') loseAccessRef.current()
      }),
      subscribe(`/topic/island/${islandId}/presence`, (body) => {
        const message = parsePresence(body)
        if (message) applyPresence(message)
      }),
      subscribe(`/topic/island/${islandId}/move`, (body) => {
        const message = parseMove(body)
        if (message) applyMove(message)
      }),
    ]
    // 스냅샷 큐를 먼저 구독한 뒤 입장을 보낸다. 같은 연결에서 보낸 프레임은 순서대로 간다.
    const enter = () => publish(`/app/island/${islandId}/enter`, {})
    awaitSnapshot()
    enter()
    const retry = setTimeout(() => {
      if (!hasSnapshot()) enter()
    }, SNAPSHOT_RETRY_MS)
    return () => {
      clearTimeout(retry)
      for (const off of offs) off()
    }
  }, [islandId, myUserId, connectionId])

  // 알림을 지워 둬야 다음에 또 내보내졌을 때 값이 바뀌어 다시 알아챈다.
  useEffect(() => {
    if (notice !== 'ISLAND_ACCESS_REVOKED') return
    clearStompNotice()
    loseAccessRef.current()
  }, [notice])
}
