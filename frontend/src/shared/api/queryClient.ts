import { QueryClient } from '@tanstack/react-query'
import { getHttpStatus } from './error'

/**
 * 서버 데이터 캐시. 서버 데이터는 이 캐시로만 다루고 Zustand에 복사하지 않는다.
 *
 * 4xx는 다시 시도해도 결과가 같으므로 재시도하지 않는다. 네트워크 오류와 5xx만 한 번 더 시도한다.
 *
 * 받은 값은 30초 동안 새것으로 본다(staleTime). 0이면 창으로 돌아오거나 같은 화면을 다시 열 때마다 같은 요청을 다시 보낸다
 * (관리자 목록에서 [더 보기]를 여러 번 누른 뒤 다른 창에 갔다 오면 모든 쪽을 차례로 다시 받음). 내가 바꾼 것과 실시간 알림은
 * invalidateQueries로 바로 다시 받으므로 이 시간과 상관없다.
 */
export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      retry: (failureCount, error) => {
        const status = getHttpStatus(error)
        if (status !== undefined && status < 500) {
          return false
        }
        return failureCount < 1
      },
    },
  },
})
