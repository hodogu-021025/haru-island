import { type QueryClient, type QueryKey } from '@tanstack/react-query'

/**
 * 바뀌었다는 실시간 알림을 받으면 queryKey의 조회를 다시 불러온다. 알림이 올 때마다 request를 부르고, 다 쓰면 dispose를 부른다.
 *
 * - 그 조회를 고치는 내 요청(mutationKey)이 아직 끝나지 않았으면 끝난 뒤로 미룬다. 먼저 다시 불러오면 아직 저장 전인 서버 값이
 *   방금 화면에 먼저 그린 내 변경을 잠깐 덮어 버린다.
 * - 미룬 동안 알림보다 늦게 시작한 조회가 있으면 그 조회는 다시 불러오지 않는다. 서버는 저장(커밋)한 뒤에 알리므로 이미 바뀐 값을 받는다.
 *   내가 바꾼 것도 나에게 알림이 오는데, 내 요청은 끝나기 전에 스스로 다시 불러오므로(onSettled) 이것이 없으면 늘 두 번 받는다.
 */
export function createLiveRefetch(
  queryClient: QueryClient,
  { queryKey, mutationKey }: { queryKey: QueryKey; mutationKey: readonly unknown[] },
): { request: () => void; dispose: () => void } {
  const mutating = () => queryClient.isMutating({ mutationKey: [...mutationKey] })
  let pending = false
  /** 마지막 알림을 받은 뒤에 시작한 조회 (queryHash). 실패하거나 취소되면 뺀다 */
  const fresh = new Set<string>()

  const offQueries = queryClient.getQueryCache().subscribe((event) => {
    if (!pending || event.type !== 'updated') return
    const { type } = event.action
    if (type === 'fetch') fresh.add(event.query.queryHash)
    // setState는 조회를 취소하고 앞의 값으로 되돌릴 때 온다 (cancelQueries).
    else if (type === 'error' || type === 'setState') fresh.delete(event.query.queryHash)
  })
  const offMutations = queryClient.getMutationCache().subscribe(() => {
    if (!pending || mutating() > 0) return
    pending = false
    void queryClient.invalidateQueries({
      queryKey,
      predicate: (query) => !fresh.has(query.queryHash),
    })
  })

  return {
    request: () => {
      if (mutating() === 0) {
        void queryClient.invalidateQueries({ queryKey })
        return
      }
      pending = true
      fresh.clear()
    },
    dispose: () => {
      offQueries()
      offMutations()
    },
  }
}
