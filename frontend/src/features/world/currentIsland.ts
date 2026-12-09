import { useMyIslands } from '@/features/island'

/*
 * 3D 화면이 보여 주는 섬이자 실시간으로 들어가는 섬(world/sync). 캘린더 같은 섬 기능을 열 때도 이 섬 번호를 넘긴다.
 *
 * 내가 속한 섬 목록(섬 기능의 useMyIslands, GET /api/islands/me)에서 초대받은 섬(MEMBER)이 있으면 그 섬, 없으면 내 섬이다
 * (specs/island.md 섬 입장). 다른 섬에 속해 있는 동안 내 섬에는 섬원이 있을 수 없어서, 내 섬을 보여 주면 늘 혼자 있게 된다.
 * 섬 관리 창에서 초대를 받아들이거나 섬에서 나가면 섬 기능이 이 목록을 다시 불러와 바로 옮긴다.
 */

/**
 * 3D 화면의 섬 번호. 받는 중이거나 받지 못했으면 islandId가 null이다 (섬 기능 버튼을 잠근다). failed는 받지 못했을 때 true.
 * 가입하면 내 섬이 생기므로(specs/island.md) 로그인한 회원에게는 늘 하나 이상 있다.
 */
export function useCurrentIsland(): { islandId: number | null; failed: boolean } {
  const { data, isError } = useMyIslands()
  const shown = data?.find((island) => island.role === 'MEMBER') ?? data?.[0]
  return { islandId: shown?.islandId ?? null, failed: isError }
}
