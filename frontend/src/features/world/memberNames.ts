import { useEffect, useMemo, useRef } from 'react'
import { useIsland } from '@/features/island'
import { useRemoteStore } from './sync/remoteStore'

/** 섬 멤버 목록에서 닉네임을 찾지 못한 사람을 화면에 적는 말 (방금 들어와 목록을 다시 받는 중이거나, 받지 못함). */
export const UNKNOWN_MEMBER = '섬 멤버'

/**
 * 이 섬 멤버들의 닉네임 (userId → 닉네임). 다른 사람 아바타 머리 위의 이름표에 쓴다.
 *
 * 실시간 메시지(스냅샷·JOIN)에는 닉네임이 없어서 섬 정보(GET /api/islands/{islandId}의 members)에서 찾는다. 섬 관리 창과
 * 같은 캐시라 요청이 늘지 않는다.
 *
 * 화면에 있는 사람 중 멤버 목록에 없는 사람(섬을 연 뒤에 들어온 섬원)이 있으면 섬 정보를 한 번 다시 받는다. 같은 사람으로는
 * 다시 받지 않는다: 다시 받아도 없으면(곧 LEAVE가 올 사람) 이름표 없이 그린다.
 */
export function useMemberNames(islandId: number | null): Record<number, string> {
  const { data, refetch, isFetching } = useIsland(islandId)
  const userIds = useRemoteStore((state) => state.userIds)
  const nicknames = useMemo(() => {
    const byId: Record<number, string> = {}
    for (const member of data?.members ?? []) byId[member.userId] = member.nickname
    return byId
  }, [data])

  // 이미 다시 받아 본 사람. 섬이 바뀌면 비운다.
  const triedRef = useRef(new Set<number>())
  useEffect(() => {
    triedRef.current = new Set()
  }, [islandId])

  useEffect(() => {
    if (!data || isFetching) return
    const unknown = userIds.filter((id) => !(id in nicknames) && !triedRef.current.has(id))
    if (unknown.length === 0) return
    for (const id of unknown) triedRef.current.add(id)
    void refetch()
  }, [data, isFetching, userIds, nicknames, refetch])

  return nicknames
}
