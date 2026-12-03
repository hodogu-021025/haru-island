import { QueryClient } from '@tanstack/react-query'
import { getHttpStatus } from './error'

/**
 * 서버 데이터 캐시. 서버 데이터는 이 캐시로만 다루고 Zustand에 복사하지 않는다.
 *
 * 4xx는 다시 시도해도 결과가 같으므로 재시도하지 않는다. 네트워크 오류와 5xx만 한 번 더 시도한다.
 */
export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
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
