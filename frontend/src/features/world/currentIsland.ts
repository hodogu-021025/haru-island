import { useQuery } from '@tanstack/react-query'
import { apiClient } from '@/shared/api'

/*
 * 3D 화면이 보여 주는 섬. 캘린더 같은 섬 기능을 열 때 이 섬 번호를 넘긴다.
 *
 * 지금은 내가 속한 섬 목록(GET /api/islands/me, specs/island.md)의 첫 섬(내 섬)이다. 섬 입장(SEND /app/island/{id}/enter,
 * world/sync)이 붙으면 "지금 들어가 있는 섬"으로 바꾼다. 섬 기능의 프론트 공개 입구(features/island)에 같은 조회가 생기면 그것을 쓴다.
 */

type MyIsland = { islandId: number; name: string; role: 'OWNER' | 'MEMBER' }

async function fetchMyIslands(): Promise<MyIsland[]> {
  const { data } = await apiClient.get<{ items: MyIsland[] }>('/islands/me')
  return data.items
}

/** 내 섬 목록 캐시 키. 섬 기능이 같은 목록을 만들면 키를 맞춘다. */
const myIslandsKey = ['islands', 'me'] as const

/**
 * 3D 화면의 섬 번호. 받는 중이거나 받지 못했으면 islandId가 null이다 (섬 기능 버튼을 잠근다). failed는 받지 못했을 때 true.
 * 가입하면 내 섬이 생기므로(specs/island.md) 로그인한 회원에게는 늘 하나 이상 있다.
 */
export function useCurrentIsland(): { islandId: number | null; failed: boolean } {
  const { data, isError } = useQuery({ queryKey: myIslandsKey, queryFn: fetchMyIslands })
  return { islandId: data?.[0]?.islandId ?? null, failed: isError }
}
