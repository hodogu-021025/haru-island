import { useQueryClient, type QueryClient } from '@tanstack/react-query'
import { useEffect, useRef } from 'react'
import { subscribe, useStompStatus } from '@/shared/ws'
import { calendarMutationKey, scheduleKeys } from './queries'
import { tripKeys } from './tripQueries'

/**
 * 캘린더를 보는 동안 다른 섬원이 일정·여행을 바꾸면 다시 불러온다 (specs/calendar.md "실시간 갱신", specs/trip.md).
 *
 * - 서버는 바뀐 사실만 보낸다({ type: 'UPDATED', scheduleId | tripId }). 내용은 REST로 다시 받으므로 알림 본문은 읽지 않는다.
 * - 이 섬의 일정·여행을 고치는 내 요청(calendarMutationKey)이 아직 끝나지 않았으면 그동안 받은 알림은 끝난 뒤로 미룬다. 먼저 다시 불러오면 아직 저장 전인 서버 값이
 *   방금 화면에 먼저 그린 내 변경(순서 바꾸기)을 잠깐 덮어 버린다.
 * - 끊겼다 다시 연결되면 그사이 알림을 못 받았을 수 있으니 한 번 다시 불러온다.
 * - 캘린더를 열 때도 한 번 다시 불러온다. 닫혀 있는 동안에는 구독하지 않아, 받아 둔 값이 기본 staleTime(30초) 안이면 그사이 바뀐 것이 안 보인다.
 *   이미 받는 중인 요청은 그대로 두어(cancelRefetch: false) 처음 열 때 같은 요청을 두 번 보내지 않는다.
 * - 연결(startStomp)은 로그인 기능이 맡는다. 연결 전에 구독해도 연결되면 걸린다.
 */
export function useCalendarLiveUpdates(islandId: number) {
  const queryClient = useQueryClient()
  const connectionId = useStompStatus((state) => state.connectionId)
  const seenConnection = useRef(connectionId)

  useEffect(() => {
    const mutationKey = calendarMutationKey(islandId)
    const schedules = deferWhileMutating(queryClient, mutationKey, () =>
      queryClient.invalidateQueries({ queryKey: scheduleKeys.island(islandId) }),
    )
    const trips = deferWhileMutating(queryClient, mutationKey, () =>
      queryClient.invalidateQueries({ queryKey: tripKeys.island(islandId) }),
    )
    const offSchedules = subscribe(`/topic/island/${islandId}/calendar`, schedules.request)
    const offTrips = subscribe(`/topic/island/${islandId}/trips`, trips.request)
    return () => {
      offSchedules()
      offTrips()
      schedules.dispose()
      trips.dispose()
    }
  }, [islandId, queryClient])

  useEffect(() => {
    const options = { cancelRefetch: false }
    void queryClient.invalidateQueries({ queryKey: scheduleKeys.island(islandId) }, options)
    void queryClient.invalidateQueries({ queryKey: tripKeys.island(islandId) }, options)
  }, [islandId, queryClient])

  useEffect(() => {
    if (connectionId === seenConnection.current) return
    seenConnection.current = connectionId
    void queryClient.invalidateQueries({ queryKey: scheduleKeys.island(islandId) })
    void queryClient.invalidateQueries({ queryKey: tripKeys.island(islandId) })
  }, [connectionId, islandId, queryClient])
}

/** refresh를 바로 부르되, mutationKey로 고치는 요청이 진행 중이면 모두 끝난 뒤에 한 번만 부른다. */
function deferWhileMutating(
  queryClient: QueryClient,
  mutationKey: readonly unknown[],
  refresh: () => Promise<void>,
) {
  const mutating = () => queryClient.isMutating({ mutationKey: [...mutationKey] })
  let pending = false
  const unsubscribe = queryClient.getMutationCache().subscribe(() => {
    if (pending && mutating() === 0) {
      pending = false
      void refresh()
    }
  })
  return {
    request: () => {
      if (mutating() > 0) pending = true
      else void refresh()
    },
    dispose: unsubscribe,
  }
}
