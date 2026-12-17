import { useEffect } from 'react'
import { useStompStatus } from '@/shared/ws'
import { joinIslandMedia, leaveIslandMedia, leaveIslandMediaOnLostConnection } from './room'

/**
 * 섬 연결(STOMP)이 다시 연결 중인 채로 이만큼 지나면 음성 방에서 나온다. 토큰 재발급이나 잠깐의 끊김은 보통 몇 초 안에 다시
 * 붙어서 그 사이에는 방에 그대로 둔다. 서버가 살아 있었다면 5초쯤에 이미 퇴장을 확정해 방에서 내보냈을 시간이다.
 */
export const LOST_CONNECTION_LEAVE_MS = 15_000

/**
 * 섬에 들어가 있는 동안 그 섬의 음성·화상 방에 들어가 있는다. 섬 화면이 부른다.
 *
 * islandId는 **섬 입장 스냅샷을 받은 뒤**의 섬이어야 한다. 서버는 지금 들어가 있는 섬의 토큰만 준다 (아니면 403).
 * null이면 방에서 나온다. 섬을 옮기면 앞 방에서 나온 뒤 새 방에 들어간다.
 *
 * 섬 연결이 멈추면(stopped) 바로, 다시 연결 중(reconnecting)인 채로 LOST_CONNECTION_LEAVE_MS가 지나면 방에서 나온다.
 * 연결이 돌아와도 자동으로 다시 들어가지 않고, 사용자가 [다시 연결]을 누른다 (specs/media.md "끊겼을 때").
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

  const stompStatus = useStompStatus((state) => state.status)
  useEffect(() => {
    if (islandId === null) return
    if (stompStatus === 'stopped') {
      void leaveIslandMediaOnLostConnection()
      return
    }
    if (stompStatus !== 'reconnecting') return
    // 그 전에 다시 붙으면(상태가 바뀌면) 타이머를 지운다.
    const timer = window.setTimeout(() => {
      void leaveIslandMediaOnLostConnection()
    }, LOST_CONNECTION_LEAVE_MS)
    return () => window.clearTimeout(timer)
  }, [islandId, stompStatus])
}
