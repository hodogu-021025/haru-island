import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef } from 'react'
import { useMe } from '@/features/auth'
import { islandKeys } from '@/features/island'
import { apiClient, createLiveRefetch } from '@/shared/api'
import { clearStompNotice, publish, subscribe, useStompStatus } from '@/shared/ws'
import { parseErrorCode, parseMeeting, parseMove, parsePresence, parseSnapshot } from './messages'
import {
  applyMeeting,
  applyMove,
  applyPresence,
  applySnapshot,
  awaitSnapshot,
  hasSnapshot,
  leaveIsland,
  startIsland,
} from './remoteStore'
import { setReportIsland } from './reportMyPose'
import { syncServerClock } from './serverClock'

/** 입장을 보내고 이만큼 지나도 스냅샷이 없으면 다시 보낸다 (specs/world.md 섬 입장 스냅샷). */
export const SNAPSHOT_RETRY_MS = 3_000
/** 스냅샷이 없을 때 입장을 다시 보내는 횟수의 끝 (처음 보낸 것은 빼고). 연결이 살아 있는데 끝내 오지 않으면 그 뒤로는 다음 연결을 기다린다. */
export const SNAPSHOT_RETRIES = 5

const SNAPSHOT_QUEUE = '/user/queue/island/snapshot'
const ERROR_QUEUE = '/user/queue/errors'

/**
 * 지금도 그 섬의 멤버인지 내 섬 목록(GET /api/islands/me)으로 확인한다. 요청이 실패하면 멤버로 본다.
 * 에러 큐의 NOT_ISLAND_MEMBER는 입장 거부와 채팅 보내기 거부가 같은 모양이라, 섬을 잃었는지는 이것으로 정한다.
 */
async function isStillMember(islandId: number): Promise<boolean> {
  try {
    const { data } = await apiClient.get<{ items: { islandId: number }[] }>('/islands/me')
    return data.items.some((island) => island.islandId === islandId)
  } catch {
    return true
  }
}

/** 섬 화면을 떠났다고 알리는 주소 (specs/world.md 퇴장). 본문은 {}. */
const LEAVE_DESTINATION = '/app/island/leave'
/** 지금 붙어 있는 섬 화면 수. 0이 되면 섬 화면을 떠난 것이다. */
let mountedScreens = 0
/** 섬 화면 밖에 있는 동안 연결을 지켜보는 것을 멈추는 함수. 섬 화면이 있으면 null. */
let stopWatchingAway: (() => void) | null = null

/**
 * 섬 화면을 떠났다고 알린다. 연결이 끊긴 순간에 떠나면 보내지지 않는데, 5초 안에 다시 붙으면 서버가 퇴장 대기를 취소해 아바타가 남는다.
 * 그래서 섬 화면으로 돌아올 때까지는 연결이 새로 맺어질 때마다 한 번 더 보낸다 (섬에 없으면 서버는 아무 일도 하지 않는다).
 */
function announceAway(): void {
  publish(LEAVE_DESTINATION, {})
  stopWatchingAway?.()
  stopWatchingAway = useStompStatus.subscribe((state, previous) => {
    if (state.connectionId !== previous.connectionId) publish(LEAVE_DESTINATION, {})
  })
}

/**
 * 이 섬의 실시간 접속자와 좌표를 맞춘다 (specs/world.md, specs/island.md 섬 입장). 섬 화면에 하나만 붙인다.
 *
 * - 실시간 연결은 켜지 않는다. 섬 화면이 로그인 기능의 useRealtimeConnection으로 켜고, 멈춘 연결(다른 탭이 가져감 등)을 다시
 *   켜는 것도 거기서 사용자가 고른다. 여기서 켜면 멈춘 연결이 화면을 다시 열 때 저절로 붙어 다른 탭과 서로 빼앗는다.
 * - 연결이 새로 맺어질 때마다(재연결, 만료 전 교체 포함) 섬 채널을 다시 구독하고 입장을 보낸다. 끊긴 사이의 변화는 스냅샷으로 메운다.
 *   이 섬에서 내보내져(4006) 다시 연결할 때는 연결 관리가 이 섬 채널 구독을 지우므로 여기서 다시 건다.
 * - 스냅샷을 3초 안에 받지 못하면 받을 때까지 3초마다 입장을 다시 보낸다 (최대 5번). 입장이 구독보다 먼저 처리되는 드문 경우가
 *   두 번 겹쳐도 다른 사람이 안 보이고 내 위치도 안 보내는 채로 남지 않게 한다.
 * - 이 섬에 들어갈 수 없게 되면 onAccessLost를 부른다. 부르는 쪽은 내 섬 목록을 다시 받아 내 섬으로 옮긴다.
 *   - 연결 알림 ISLAND_ACCESS_REVOKED(4006)이고 빠진 섬(noticeIslandId)이 이 섬이거나 알 수 없을 때: 바로 부른다.
 *     다른 섬에서 빠진 것이면(그 섬 채널을 아직 구독 중이었음) 이 섬은 그대로 두고 내 섬 목록만 다시 받는다. 다른 섬에서 빠질 때 오는
 *     ISLAND_REMOVED 알림은 연결을 닫으면 오지 않기 때문이다.
 *   - 에러 큐의 NOT_ISLAND_MEMBER: 채팅 보내기 거부도 같은 코드로 오므로(specs/chat.md), 스냅샷을 기다리는 동안 온 것만 보고
 *     내 섬 목록에 그 섬이 없을 때만 부른다. 스냅샷을 받은 뒤 내보내지면 4006이 온다.
 *
 * - 섬 화면을 떠나면(관리자 화면·결제 화면으로 이동) 서버에 퇴장을 알린다. 실시간 연결은 화면을 옮겨도 유지되어서, 알리지 않으면
 *   다른 사람 화면에 멈춘 내 아바타가 남는다. 탭을 닫거나 새로고침할 때는 연결이 끊겨 서버가 5초 뒤 퇴장시킨다.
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
  const noticeIslandId = useStompStatus((state) => state.noticeIslandId)
  const queryClient = useQueryClient()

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

  // 섬 화면을 떠나면 서버에 알린다. 개발 모드(StrictMode)는 화면을 붙였다 바로 뗐다 다시 붙이는데, 그때 퇴장을 보내면 뒤따르는
  // 입장과 순서가 바뀌어 처리될 수 있다 (서버는 한 연결의 메시지를 여러 스레드로 나눠 처리한다). 그래서 한 박자 늦춰, 그사이
  // 화면이 다시 붙지 않았을 때만 보낸다.
  useEffect(() => {
    mountedScreens += 1
    stopWatchingAway?.()
    stopWatchingAway = null
    return () => {
      mountedScreens -= 1
      window.setTimeout(() => {
        if (mountedScreens === 0) announceAway()
      }, 0)
    }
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
    let active = true
    let checking = false
    const myIslands = createLiveRefetch(queryClient, {
      queryKey: islandKeys.mine(),
      mutationKey: islandKeys.applyTheme,
    })
    const offs = [
      myIslands.dispose,
      subscribe(SNAPSHOT_QUEUE, (body) => {
        const snapshot = parseSnapshot(body)
        if (!snapshot || snapshot.islandId !== islandId) return
        // 이번 입장의 스냅샷을 이미 받았으면 버린다. 스냅샷이 늦어 입장을 다시 보냈을 때 두 번째 답이 오는데, 그 뒤의 변화는 알림과 이동이
        // 이미 채우고 있다. 늦게 온 스냅샷으로 덮으면 그 사이 나간 사람이 다시 그려져 남거나(나감 알림은 다시 오지 않음) 들어온 사람이 빠진다.
        // 다시 연결하거나 섬을 옮기면 awaitSnapshot·startIsland가 받지 않은 상태로 되돌려 새 스냅샷은 받는다.
        if (hasSnapshot()) return
        if (snapshot.serverTime) syncServerClock(snapshot.serverTime)
        applySnapshot(snapshot)
        setReportIsland(islandId)
      }),
      subscribe(ERROR_QUEUE, (body) => {
        // 입장이 받아들여진 뒤의 NOT_ISLAND_MEMBER는 채팅 같은 다른 요청의 거부라 섬을 잃은 것이 아니다.
        if (parseErrorCode(body) !== 'NOT_ISLAND_MEMBER' || hasSnapshot() || checking) return
        checking = true
        void isStillMember(islandId).then((member) => {
          checking = false
          // 확인하는 사이 섬을 옮겼거나 다시 연결됐으면 이 결과는 쓰지 않는다.
          if (active && !member && !hasSnapshot()) loseAccessRef.current()
        })
      }),
      subscribe(`/topic/island/${islandId}/presence`, (body) => {
        const message = parsePresence(body)
        if (!message) return
        applyPresence(message)
        // 섬 목록의 theme도 새로 받는다. 섬을 옮기거나 다시 연결할 때 스냅샷 전까지 그 값으로 그리므로, 옛 테마가 잠깐 보이지 않게 한다.
        if (message.type === 'THEME') myIslands.request()
      }),
      subscribe(`/topic/island/${islandId}/move`, (body) => {
        const message = parseMove(body)
        if (message) applyMove(message)
      }),
      subscribe(`/topic/island/${islandId}/meeting`, (body) => {
        const message = parseMeeting(body)
        if (message) applyMeeting(message)
      }),
    ]
    // 스냅샷 큐를 먼저 구독한 뒤 입장을 보낸다. 같은 연결에서 보낸 프레임은 순서대로 간다.
    const enter = () => publish(`/app/island/${islandId}/enter`, {})
    awaitSnapshot()
    enter()
    let retries = 0
    const retry = setInterval(() => {
      // 받았거나, 다 썼거나, 이 섬에 들어갈 수 없다고 알았으면 그만 보낸다.
      if (hasSnapshot() || retries >= SNAPSHOT_RETRIES || lostIslandRef.current === islandId) {
        clearInterval(retry)
        return
      }
      retries += 1
      enter()
    }, SNAPSHOT_RETRY_MS)
    return () => {
      active = false
      clearInterval(retry)
      for (const off of offs) off()
    }
  }, [islandId, myUserId, connectionId, queryClient])

  // 알림을 지워 둬야 다음에 또 내보내졌을 때 값이 바뀌어 다시 알아챈다.
  useEffect(() => {
    if (notice !== 'ISLAND_ACCESS_REVOKED') return
    clearStompNotice()
    if (noticeIslandId !== null && noticeIslandId !== islandId) {
      void queryClient.invalidateQueries({ queryKey: islandKeys.all })
      return
    }
    loseAccessRef.current()
  }, [notice, noticeIslandId, islandId, queryClient])
}
