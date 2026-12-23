import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { islandKeys, useMyIslands, type MyIsland } from '@/features/island'
import styles from './WorldPage.module.css'

/**
 * 보고 있던 섬에서 빠져 내 섬으로 옮겨졌을 때 왼쪽 위에 까닭을 알린다 (specs/island.md "섬 입장").
 * 섬장이 탈퇴해 섬이 지워졌거나 섬장이 내보낸 경우다. [확인]을 누르거나 다른 섬으로 옮기면 사라진다.
 *
 * 연결 알림(4006)이 아니라 내 섬 목록에서 사라졌는지로 안다. 끊긴 사이에 빠지면 4006이 오지 않고, 다시 연결된 뒤 목록만 바뀐다.
 *
 * @param current 지금 섬 (useCurrentIsland)
 * @param canAct 버튼을 누를 수 있는지. 다른 창이 떠 있으면 잠근다
 */
export function LostIslandNotice({
  current,
  canAct,
}: {
  current: MyIsland | null
  canAct: boolean
}) {
  const queryClient = useQueryClient()
  const { data: islands } = useMyIslands()
  const [lostName, setLostName] = useState<string | null>(null)
  /** 마지막으로 보던 섬과 그 섬을 보기 시작한 시각. */
  const seenRef = useRef<{ island: MyIsland; since: number } | null>(null)

  useEffect(() => {
    if (!islands || !current) {
      // 다른 계정으로 바뀌면 목록을 비우고 새로 받는다. 앞 계정의 섬을 빠진 섬으로 보지 않게 잊는다.
      seenRef.current = null
      return
    }
    const seen = seenRef.current
    const moved = seen !== null && seen.island.islandId !== current.islandId
    seenRef.current = { island: current, since: seen && !moved ? seen.since : Date.now() }
    if (!moved) return
    const gone = !islands.some((island) => island.islandId === seen.island.islandId)
    // 섬 관리에서 스스로 나간 것이면 알리지 않는다. 나갔다가 다시 들어온 섬에서 내보내질 수 있어, 이번에 보기 시작한 뒤의 나가기만 본다.
    const leftByMe = queryClient.getMutationCache().find({
      mutationKey: islandKeys.leave,
      predicate: ({ state }) =>
        state.variables === seen.island.islandId &&
        state.status !== 'error' &&
        state.submittedAt >= seen.since,
    })
    setLostName(gone && !leftByMe ? seen.island.name : null)
  }, [islands, current, queryClient])

  if (lostName === null) return null
  return (
    <div className={styles.realtimeStopped} role="alert">
      <p className={styles.realtimeText}>
        <strong>{lostName}</strong>: 섬이 사라졌거나 섬에서 나가게 되어 내 섬으로 돌아왔어요.
      </p>
      <button
        type="button"
        className={styles.realtimeButton}
        onClick={() => setLostName(null)}
        disabled={!canAct}
      >
        확인
      </button>
    </div>
  )
}
