import { useEffect } from 'react'
import {
  PROXIMITY_INTERVAL_MS,
  updateProximity,
  useIslandMedia,
  type GroundPoint,
} from '@/features/media'
import { useStompStatus } from '@/shared/ws'
import { releaseVoice, useRemoteStore } from './remoteStore'
import { getMyPosition } from './reportMyPose'

/**
 * 섬의 근접 음성·화상을 켠다 (specs/media.md "열린 공간: 거리 기반 연결"). 섬 화면이 한 번 부른다: useIslandVoice()
 * 버튼·안내·영상은 features/media의 MicButton·CameraButton·MediaControls·VideoGrid를 섬 화면이 원하는 자리에 둔다.
 *
 * - 스냅샷을 받아 섬에 들어간 뒤에만 그 섬의 음성 방에 들어간다. 서버는 지금 들어가 있는 섬의 토큰만 준다 (아니면 403).
 *   섬을 옮기면 앞 방에서 나온 뒤 새 섬의 스냅샷을 받고 들어간다. 다시 연결하는 동안에는 방에 그대로 있는다.
 * - 다른 탭에 밀려나면 나오고, 사용자가 [여기로 할게요]로 돌아오면 새 스냅샷을 받은 뒤 다시 들어간다 (마이크·카메라는 꺼진 채).
 * - PROXIMITY_INTERVAL_MS(0.3초)마다 내 위치와 다른 사람들의 위치를 media에 넘겨, 누구를 듣고 볼지 정하게 한다.
 *   매 프레임 하지 않는다. 다른 사람의 위치는 화면이 보간해 그리는 자리가 아니라 마지막으로 받은 목표 좌표다
 *   (5m·6m 문턱 사이에 여유가 있어 이 차이로 켜졌다 꺼졌다 하지 않는다).
 * - 거리 규칙(5m·6m, 볼륨, 영상 5명)은 media가 갖고, 여기서는 좌표를 읽어 넘기기만 한다.
 */
export function useIslandVoice(): void {
  const islandId = useRemoteStore((state) => state.voiceIslandId)
  useIslandMedia(islandId)

  const replaced = useStompStatus(
    (state) => state.status === 'stopped' && state.stopReason === 'REPLACED',
  )
  useEffect(() => {
    if (replaced) releaseVoice()
  }, [replaced])

  useEffect(() => {
    if (islandId === null) return
    const timer = window.setInterval(() => {
      const me = getMyPosition()
      // 들어간 뒤 내 아바타가 아직 한 프레임도 그려지지 않았다. 다음 차례에 본다.
      if (me === null) return
      const { userIds, poses } = useRemoteStore.getState()
      const others = new Map<number, GroundPoint>()
      for (const userId of userIds) {
        const pose = poses[userId]
        if (pose) others.set(userId, { x: pose.x, z: pose.z })
      }
      updateProximity(me, others)
    }, PROXIMITY_INTERVAL_MS)
    return () => window.clearInterval(timer)
  }, [islandId])
}
