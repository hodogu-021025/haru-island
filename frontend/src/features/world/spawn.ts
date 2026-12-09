import { useMemo } from 'react'
import { useIsland } from '@/features/island'
import { SPAWN_POINTS } from './terrain/islandLayout'

/**
 * 섬에 들어올 때 내가 설 자리. key(섬 번호)가 바뀌면 그 섬의 자리로 옮긴다.
 *
 * - ready가 false면 아직 자리를 정할 수 없다 (멤버 목록이나 내 정보를 받는 중). 그동안은 좌표를 보내지 않는다.
 * - point가 null이면 옮기지 않는다 (목록을 받지 못했거나 내가 목록에 없음). 그때는 서 있던 자리를 그대로 보낸다.
 */
export type SpawnPlan = { key: number; ready: boolean; point: { x: number; z: number } | null }

/**
 * 이 섬에서 내가 처음 설 자리. 섬 멤버 목록에서 내 순서(섬장이 먼저, 그다음 들어온 순서)로 SPAWN_POINTS를 고른다.
 * 섬 인원 상한이 자리 수와 같아서, 같은 섬 사람끼리는 겹치지 않는다. 다른 사람 화면에도 내가 보내는 좌표대로 그 자리에 보인다.
 *
 * 멤버 목록은 이름표(useMemberNames)·섬 관리 창과 같은 캐시라 요청이 늘지 않는다. 섬이 없으면(개발 화면) null.
 * 섬 번호·준비 여부·자리가 같으면 같은 객체를 돌려준다 (다시 받은 목록이 같으면 받는 쪽이 다시 그리지 않게).
 *
 * @param myUserId 내 회원 번호. undefined면 아직 받는 중, null이면 받지 못함
 */
export function useSpawnPoint(
  islandId: number | null,
  myUserId: number | null | undefined,
): SpawnPlan | null {
  const { data, isPending } = useIsland(islandId)
  const ready = islandId !== null && myUserId !== undefined && !isPending
  const order =
    ready && myUserId !== null && data
      ? data.members.findIndex((member) => member.userId === myUserId)
      : -1
  const point = order >= 0 ? (SPAWN_POINTS[order % SPAWN_POINTS.length] ?? null) : null
  const x = point?.x ?? null
  const z = point?.z ?? null
  return useMemo(
    () =>
      islandId === null
        ? null
        : { key: islandId, ready, point: x === null || z === null ? null : { x, z } },
    [islandId, ready, x, z],
  )
}
