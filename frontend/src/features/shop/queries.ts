import { useMemo } from 'react'
import { useQuery } from '@tanstack/react-query'
import { shopApi } from './shopApi'

/** 미리보기 화면은 회원 번호 대신 'preview'를 쓴다 */
type ShopUser = number | 'preview'

/** 상점의 조회·요청 키. 회원별 키 하나 아래에 두어, 그 회원의 상점 값을 한 번에 다시 받을 수 있다. */
export const shopKeys = {
  /** 회원을 가리지 않은 앞부분 */
  root: ['member-shop'] as const,
  all: (userId: ShopUser) => ['member-shop', userId] as const,
  wallet: (userId: ShopUser) => ['member-shop', userId, 'wallet'] as const,
  items: (userId: ShopUser) => ['member-shop', userId, 'items'] as const,
  owned: (userId: ShopUser) => ['member-shop', userId, 'owned'] as const,
  draws: (userId: ShopUser) => ['member-shop', userId, 'draws'] as const,
  /** 조개를 쓰는 요청(mutationKey) */
  purchase: (userId: ShopUser) => ['member-shop', userId, 'purchase'] as const,
  draw: (userId: ShopUser) => ['member-shop', userId, 'draw'] as const,
}

/**
 * 그 회원이 뽑아 가진 캐릭터·펫의 모델 이름. 캐릭터 창이 갖지 않은 것을 잠그는 데 쓴다.
 * models가 null이면 아직 받는 중이거나(failed가 false) 받지 못한 것이다(failed가 true).
 */
export function useDrawnModels(userId: number): {
  models: ReadonlySet<string> | null
  failed: boolean
} {
  const draws = useQuery({ queryKey: shopKeys.draws(userId), queryFn: shopApi.draws })
  const models = useMemo(
    () =>
      draws.data
        ? new Set(draws.data.items.filter((item) => item.owned).map((item) => item.assetKey))
        : null,
    [draws.data],
  )
  return { models, failed: models === null && draws.isError }
}
