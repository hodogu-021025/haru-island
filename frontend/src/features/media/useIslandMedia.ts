import { useEffect } from 'react'
import { joinIslandMedia, leaveIslandMedia } from './room'

/**
 * 섬에 들어가 있는 동안 그 섬의 음성·화상 방에 들어가 있는다. 섬 화면이 부른다.
 *
 * islandId는 **섬 입장 스냅샷을 받은 뒤**의 섬이어야 한다. 서버는 지금 들어가 있는 섬의 토큰만 준다 (아니면 403).
 * null이면 방에서 나온다. 섬을 옮기면 앞 방에서 나온 뒤 새 방에 들어간다.
 *
 * 예: useIslandMedia(enteredIslandId)
 */
export function useIslandMedia(islandId: number | null): void {
  useEffect(() => {
    if (islandId === null) return
    void joinIslandMedia(islandId)
    return () => {
      void leaveIslandMedia()
    }
  }, [islandId])
}
