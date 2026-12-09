import { useIsland } from '@/features/island'
import { SPAWN_POINTS } from './terrain/islandLayout'

/** 섬에 들어올 때 내가 설 자리. key가 바뀌면(다른 섬) 그 자리로 옮긴다. */
export type SpawnPoint = { key: number; x: number; z: number }

/**
 * 이 섬에서 내가 처음 설 자리. 섬 멤버 목록에서 내 순서(섬장이 먼저, 그다음 들어온 순서)로 SPAWN_POINTS를 고른다.
 * 섬 인원 상한이 자리 수와 같아서, 같은 섬 사람끼리는 겹치지 않는다. 다른 사람 화면에도 내가 보내는 좌표대로 그 자리에 보인다.
 *
 * 멤버 목록은 이름표(useMemberNames)·섬 관리 창과 같은 캐시라 요청이 늘지 않는다. 목록을 받기 전이나 내가 목록에 없으면 null
 * (그동안은 서 있던 자리 그대로).
 */
export function useSpawnPoint(islandId: number | null, myUserId: number | null): SpawnPoint | null {
  const { data } = useIsland(islandId)
  if (islandId === null || myUserId === null || !data) return null
  const order = data.members.findIndex((member) => member.userId === myUserId)
  if (order < 0) return null
  const point = SPAWN_POINTS[order % SPAWN_POINTS.length] ?? SPAWN_POINTS[0]
  return point ? { key: islandId, x: point.x, z: point.z } : null
}
