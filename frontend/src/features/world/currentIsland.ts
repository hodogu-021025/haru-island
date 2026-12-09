import { useMyIslands } from '@/features/island'

/*
 * 3D 화면이 보여 주는 섬. 캘린더 같은 섬 기능을 열 때 이 섬 번호를 넘긴다.
 *
 * 지금은 내가 속한 섬 목록(섬 기능의 useMyIslands, GET /api/islands/me)에서 내 섬이다. 섬 입장(SEND /app/island/{id}/enter,
 * world/sync)이 붙으면 "지금 들어가 있는 섬"으로 바꾼다. 섬 관리 창에서 초대를 받아들이거나 섬에서 나가면 섬 기능이 이 목록을
 * 다시 불러온다.
 */

/**
 * 3D 화면의 섬 번호. 받는 중이거나 받지 못했으면 islandId가 null이다 (섬 기능 버튼을 잠근다). failed는 받지 못했을 때 true.
 * 가입하면 내 섬이 생기므로(specs/island.md) 로그인한 회원에게는 늘 하나 이상 있다.
 */
export function useCurrentIsland(): { islandId: number | null; failed: boolean } {
  const { data, isError } = useMyIslands()
  const mine = data?.find((island) => island.role === 'OWNER') ?? data?.[0]
  return { islandId: mine?.islandId ?? null, failed: isError }
}
