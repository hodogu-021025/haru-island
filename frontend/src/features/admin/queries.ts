import { useQuery } from '@tanstack/react-query'
import { fetchAdminMe } from './api'

export const adminKeys = {
  me: ['admin', 'me'] as const,
}

/** 관리자 화면 입장 확인. 401·403은 다시 시도해도 같으므로 재시도하지 않는다. */
export function useAdminMe(enabled: boolean) {
  return useQuery({
    queryKey: adminKeys.me,
    queryFn: fetchAdminMe,
    enabled,
    retry: false,
    staleTime: 60_000,
  })
}
