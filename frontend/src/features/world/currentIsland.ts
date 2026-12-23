import { useCallback } from 'react'
import { create } from 'zustand'
import { useMyIslands, type MyIsland } from '@/features/island'
import { getApiError } from '@/shared/api'

/*
 * 3D 화면이 보여 주는 섬이자 실시간으로 들어가는 섬(world/sync). 캘린더 같은 섬 기능을 열 때도 이 섬 번호를 넘긴다.
 *
 * 내가 속한 섬 목록(섬 기능의 useMyIslands, GET /api/islands/me)에서 고른다 (specs/island.md 섬 입장).
 * - 기본은 초대받은 섬(MEMBER)이 있으면 그 섬, 없으면 내 섬이다. 다른 섬에 속해 있는 동안 내 섬에는 섬원이 있을 수 없어서,
 *   내 섬을 보여 주면 늘 혼자 있게 된다.
 * - 섬이 둘이면 [섬 이동]으로 다른 섬으로 옮긴다. 고른 섬은 이 탭의 메모리에만 두어 새로고침하면 기본으로 돌아간다.
 * - 고른 섬이 목록에 없으면(나감·내보내짐) 기본을 쓴다. 고른 뒤에 초대받은 섬이 바뀌었으면(새 초대를 받아들임) 그 섬으로 간다.
 * 섬 관리 창에서 초대를 받아들이거나 섬에서 나가면 섬 기능이 이 목록을 다시 불러와 바로 옮긴다.
 */

type Choice = {
  /** 고른 섬 */
  islandId: number
  /** 고를 때의 초대받은 섬. 지금과 다르면 고른 값을 쓰지 않는다 */
  memberIslandId: number | null
}

const useChoiceStore = create<{ choice: Choice | null }>(() => ({ choice: null }))

/** 지금 섬과, 옮겨 갈 수 있는 다른 섬. */
type CurrentIsland = {
  /** 받는 중이거나 받지 못했으면 null (섬 기능 버튼을 잠근다) */
  islandId: number | null
  /** 지금 섬. 받기 전에는 null */
  current: MyIsland | null
  /** 옮겨 갈 다른 섬. 섬이 하나면 null */
  other: MyIsland | null
  /** 다른 섬으로 옮긴다. 다른 섬이 없으면 아무것도 하지 않는다 */
  moveToOther: () => void
  /** 섬 목록을 받지 못했으면 true. 다시 받는 중에는 false */
  failed: boolean
  /** 서버에 닿지 못해 받지 못했으면 true. 서버가 이유를 준 오류는 false */
  unreachable: boolean
  /** 받지 못한 섬 목록을 다시 받는다. 받았거나 받는 중이면 null */
  retry: (() => void) | null
}

/**
 * 3D 화면의 섬. 가입하면 내 섬이 생기므로(specs/island.md) 로그인한 회원에게는 늘 하나 이상 있다.
 */
export function useCurrentIsland(): CurrentIsland {
  const { data, error, isError, isFetching, refetch } = useMyIslands()
  const choice = useChoiceStore((state) => state.choice)
  const current = pickIsland(data ?? [], choice)
  const other = data?.find((island) => island.islandId !== current?.islandId) ?? null
  const otherId = other?.islandId ?? null
  const memberIslandId = memberIslandOf(data ?? [])
  const moveToOther = useCallback(() => {
    if (otherId !== null) useChoiceStore.setState({ choice: { islandId: otherId, memberIslandId } })
  }, [otherId, memberIslandId])
  const failed = isError && !isFetching
  return {
    islandId: current?.islandId ?? null,
    current,
    other,
    moveToOther,
    failed,
    unreachable: failed && getApiError(error) === undefined,
    retry: failed ? () => void refetch() : null,
  }
}

function pickIsland(islands: MyIsland[], choice: Choice | null): MyIsland | null {
  const memberIslandId = memberIslandOf(islands)
  if (choice && choice.memberIslandId === memberIslandId) {
    const chosen = islands.find((island) => island.islandId === choice.islandId)
    if (chosen) return chosen
  }
  return islands.find((island) => island.role === 'MEMBER') ?? islands[0] ?? null
}

function memberIslandOf(islands: MyIsland[]): number | null {
  return islands.find((island) => island.role === 'MEMBER')?.islandId ?? null
}
