import { apiClient } from '@/shared/api'

/** 한 번에 받는 채팅 기록 수. 서버 기본값과 같다 (ChatMessageController). */
const CHAT_PAGE_SIZE = 50

/**
 * 채팅 메시지 하나 (specs/chat.md "GET /api/islands/{islandId}/chat-messages 응답").
 *
 * content는 관리자가 가린 메시지면 "관리자가 가린 메시지입니다", 아니면 금칙어만 ***로 바꾼 내용이다.
 * 원문은 서버 밖으로 나오지 않는다.
 */
export type ChatMessage = {
  id: number
  senderId: number
  /** 탈퇴했으면 "탈퇴한 사용자" */
  senderName: string
  content: string
  blinded: boolean
  /** ISO 시각 */
  sentAt: string
}

/**
 * 섬의 채팅 기록. before 없이 부르면 최근 것부터 50개를, 오래된 것이 앞에 오게 준다.
 * 위로 더 보려면 지금 가진 것 중 가장 오래된 메시지의 id를 before에 준다.
 */
export async function fetchChatMessages(islandId: number, before?: number): Promise<ChatMessage[]> {
  const { data } = await apiClient.get<{ items: ChatMessage[] }>(
    `/islands/${islandId}/chat-messages`,
    { params: { before, size: CHAT_PAGE_SIZE } },
  )
  return data.items
}
