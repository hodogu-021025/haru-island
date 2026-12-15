import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef } from 'react'
import { subscribe, useStompStatus } from '@/shared/ws'
import type { ChatMessage } from './api'
import { chatKeys } from './queries'

/** 섬의 전체 채팅 채널 (specs/chat.md). */
export function chatTopic(islandId: number): string {
  return `/topic/island/${islandId}/chat`
}

/** 이 화면이 아는 채팅 소식. 서버는 다른 type을 더 보낼 수 있다. */
export type ChatEvent =
  { kind: 'message'; message: ChatMessage } | { kind: 'blinded'; messageId: number }

/**
 * 서버가 보낸 JSON에서 아는 소식만 꺼낸다. 모르는 type이나 모양이 틀린 것은 null (버린다).
 *
 * 새 메시지(type MESSAGE)는 기록 조회 응답과 칸 이름이 다르다 (서버의 ChatMessageEvent, specs/chat.md).
 * 실시간은 userId·nickname이고 blinded가 없다 (방금 보낸 메시지는 가려졌을 수 없다).
 * 여기서 기록 조회의 모양(ChatMessage)으로 맞춰, 화면과 캐시는 한 가지 모양만 다루게 한다.
 */
export function parseChatEvent(body: unknown): ChatEvent | null {
  if (typeof body !== 'object' || body === null) return null
  const fields = body as Record<string, unknown>
  if (fields.type === 'BLINDED') {
    if (typeof fields.messageId !== 'number') return null
    return { kind: 'blinded', messageId: fields.messageId }
  }
  if (fields.type !== 'MESSAGE') return null
  if (
    typeof fields.id !== 'number' ||
    typeof fields.userId !== 'number' ||
    typeof fields.nickname !== 'string' ||
    typeof fields.content !== 'string' ||
    typeof fields.sentAt !== 'string'
  ) {
    return null
  }
  return {
    kind: 'message',
    message: {
      id: fields.id,
      senderId: fields.userId,
      senderName: fields.nickname,
      content: fields.content,
      blinded: false,
      sentAt: fields.sentAt,
    },
  }
}

/**
 * 지금 들어가 있는 섬의 채팅을 실시간으로 받아 기록 캐시에 넣는다. 채팅창에 하나 붙인다.
 *
 * 받은 메시지를 따로 들고 있지 않고 TanStack Query 캐시에 넣는다
 * (CONVENTIONS "WebSocket으로 받은 서버 데이터는 Query 캐시에"). 그래서 화면은 기록과 실시간을 구분하지 않는다.
 * 이미 있는 id는 더하지 않는다 (기록을 불러오는 사이에 같은 메시지를 받을 수 있다).
 * 관리자가 가린 소식에는 messageId만 와서, 가린 뒤 보여 줄 문구를 화면에 또 적지 않으려고 기록을 다시 불러온다.
 * 끊긴 사이에 온 메시지는 받지 못하므로, 다시 연결되면(connectionId가 바뀌면) 기록을 다시 불러와 빈 곳을 채운다 (shared/ws).
 * 로그아웃(stopStomp)하면 구독이 지워지므로, 연결이 다시 시작되면(idle을 벗어나면) 다시 구독한다.
 */
export function useChatLive(islandId: number | null): void {
  const queryClient = useQueryClient()
  const started = useStompStatus((state) => state.status !== 'idle')
  // 연결된 동안만 값이 있다 (끊기면 0). 연결이 새로 맺어질 때마다 바뀐다.
  const connectionId = useStompStatus((state) =>
    state.status === 'connected' ? state.connectionId : 0,
  )
  // 마지막으로 맺어졌던 연결. 0이면 이 화면에서 아직 연결된 적이 없다.
  const lastConnectionRef = useRef(0)

  useEffect(() => {
    if (connectionId === 0 || islandId === null) return
    const reconnected =
      lastConnectionRef.current !== 0 && lastConnectionRef.current !== connectionId
    lastConnectionRef.current = connectionId
    if (reconnected) void queryClient.invalidateQueries({ queryKey: chatKeys.messages(islandId) })
  }, [connectionId, islandId, queryClient])

  useEffect(() => {
    if (!started || islandId === null) return
    return subscribe(chatTopic(islandId), (body) => {
      const event = parseChatEvent(body)
      if (event === null) return
      if (event.kind === 'blinded') {
        void queryClient.invalidateQueries({ queryKey: chatKeys.messages(islandId) })
        return
      }
      queryClient.setQueryData<ChatMessage[]>(chatKeys.messages(islandId), (messages) =>
        messages === undefined || messages.some((message) => message.id === event.message.id)
          ? messages
          : [...messages, event.message],
      )
    })
  }, [started, islandId, queryClient])
}
