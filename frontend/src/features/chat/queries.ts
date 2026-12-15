import { useQuery } from '@tanstack/react-query'
import { fetchChatMessages } from './api'

/**
 * 채팅 쿼리 키. 실시간(STOMP)으로 받은 새 메시지도 이 캐시에 넣는다
 * (CONVENTIONS "WebSocket으로 받은 서버 데이터는 Query 캐시에").
 */
export const chatKeys = {
  all: ['chat'] as const,
  messages: (islandId: number) => ['chat', 'messages', islandId] as const,
}

/** 섬의 채팅 기록 (최근 50개, 오래된 것이 앞). 섬이 정해지기 전에는 부르지 않는다. */
export function useChatMessages(islandId: number | null) {
  return useQuery({
    queryKey: chatKeys.messages(islandId ?? 0),
    queryFn: () => fetchChatMessages(islandId ?? 0),
    enabled: islandId !== null,
  })
}
