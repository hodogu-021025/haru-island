import { useMemo } from 'react'
import { useQuery } from '@tanstack/react-query'
import { shopApi } from './shopApi'

/** 뽑기 목록의 캐시 키. 상점의 키(['member-shop', 회원]) 아래에 두어, 뽑고 나면 상점의 다른 값과 함께 다시 받는다. */
export const drawsKey = (userId: number | 'preview') => ['member-shop', userId, 'draws'] as const

/**
 * 그 회원이 뽑아 가진 캐릭터·펫의 모델 이름. 캐릭터 창이 갖지 않은 것을 잠그는 데 쓴다.
 * 아직 받지 못했으면 null (무엇이 잠겼는지 모름).
 */
export function useDrawnModels(userId: number | null): ReadonlySet<string> | null {
  const draws = useQuery({
    queryKey: drawsKey(userId ?? 0),
    queryFn: shopApi.draws,
    enabled: userId !== null,
  })
  return useMemo(
    () =>
      draws.data
        ? new Set(draws.data.items.filter((item) => item.owned).map((item) => item.assetKey))
        : null,
    [draws.data],
  )
}
