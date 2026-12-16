import { apiClient } from '@/shared/api'

/** LiveKit 방에 들어갈 때 쓰는 주소와 토큰 (specs/media.md "토큰 발급"). 토큰은 10분 안에 써야 한다 (들어간 뒤에는 끊기지 않음). */
export type MediaToken = {
  /** LiveKit 접속 주소 (wss://...) */
  url: string
  token: string
  /** 서버가 정한 방 이름 (island-{islandId}). 화면에는 쓰지 않고 로그에만 남긴다 */
  roomName: string
}

/**
 * 섬 열린 공간 방의 토큰을 받는다. 지금 그 섬에 들어가 있어야 한다 (섬 입장 스냅샷을 받은 뒤).
 * - 403 NOT_ISLAND_MEMBER: 그 섬에 들어가 있지 않음
 * - 503 MEDIA_UNAVAILABLE: 서버에 LiveKit 설정이 없음. 음성·화상 버튼만 끈다
 */
export async function fetchIslandMediaToken(islandId: number): Promise<MediaToken> {
  const { data } = await apiClient.post<MediaToken>(`/livekit/islands/${islandId}/token`)
  return data
}
