import { useEffect } from 'react'
import { useQueryClient, type QueryClient } from '@tanstack/react-query'
import { useRealtimeChecking } from '@/features/auth'
import { getApiError } from '@/shared/api'
import { useStompStatus } from '@/shared/ws'

/**
 * 서버와 끊겨 다시 잇는 중이거나, 잇지 못해 [다시 연결]을 보여 주는 중인지. 이때는 왼쪽 위에 연결 안내(RealtimeNotice) 하나만 띄운다:
 * 같은 이유로 함께 실패한 다른 안내를 겹쳐 띄우지 않는다 (specs/auth.md "실시간 연결").
 *
 * 다른 탭이 연결을 가져갔거나 관리자가 끊었으면 false다. 서버는 닿으므로 다른 오류는 따로 알릴 일이다.
 */
export function useReconnecting(): boolean {
  const status = useStompStatus((state) => state.status)
  const stopReason = useStompStatus((state) => state.stopReason)
  const checking = useRealtimeChecking()
  if (status === 'reconnecting') return true
  if (status !== 'stopped') return false
  return (
    checking ||
    (stopReason !== 'REPLACED' &&
      stopReason !== 'FORCE_DISCONNECTED' &&
      stopReason !== 'OTHER_DEVICE_LOGIN')
  )
}

/** 끊긴 동안 받지 못한 것을 다시 받아 볼 간격 */
const REFETCH_INTERVAL_MS = 10_000

/**
 * 서버에 닿지 못해 받지 못한 데이터(화면이 쓰는 것만)를 저절로 다시 받는다. 끊긴 동안 안내를 감췄으므로 [다시 시도]를 누르게 하지 않는다.
 * 섬 화면이 한 번 부른다.
 *
 * - 연결이 새로 맺어지면 바로 받는다. effect로 connectionId를 보지 않고 구독하는 것은, 다시 그리기 전에 받기를 시작해야 연결된 순간
 *   옛 오류가 잠깐 보이지 않기 때문이다.
 * - 다시 잇는 동안에도 가끔 받아 본다. 실시간 연결만 막히고 API는 되는 망에서, 캘린더 등이 이유도 버튼도 없이 잠긴 채로 남지 않게 한다.
 *
 * @param reconnecting 다시 잇는 중인지 (useReconnecting)
 */
export function useRefetchFailed(reconnecting: boolean): void {
  const queryClient = useQueryClient()
  useEffect(
    () =>
      useStompStatus.subscribe((state, previous) => {
        if (state.connectionId !== previous.connectionId) refetchFailed(queryClient)
      }),
    [queryClient],
  )
  useEffect(() => {
    if (!reconnecting) return
    const timer = window.setInterval(() => refetchFailed(queryClient), REFETCH_INTERVAL_MS)
    return () => window.clearInterval(timer)
  }, [reconnecting, queryClient])
}

function refetchFailed(queryClient: QueryClient): void {
  void queryClient.refetchQueries({
    type: 'active',
    predicate: ({ state }) => state.status === 'error' && getApiError(state.error) === undefined,
  })
}
