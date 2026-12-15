import { useEffect } from 'react'
import { publish, subscribe, useStompStatus } from '@/shared/ws'
import { clearBubbles, showBubble } from './bubbleStore'

/** 가까이 있는 사람이 보낸 근접 말풍선이 오는 내 개인 큐 (specs/chat.md). */
const LOCAL_CHAT_QUEUE = '/user/queue/chat/local'

/** 받은 근접 말풍선 (서버의 LocalChatEvent). 이 주소로는 근접 말풍선만 와서 type이 없고, 저장하지 않아 id도 없다. */
export type LocalChat = {
  fromUserId: number
  /** 탈퇴했으면 "탈퇴한 사용자" */
  fromNickname: string
  /** 금칙어만 ***로 바꾼 내용 */
  content: string
  /** ISO 시각 */
  sentAt: string
}

/** 서버가 보낸 JSON에서 근접 말풍선을 꺼낸다. 모양이 틀리면 null (버린다). */
export function parseLocalChat(body: unknown): LocalChat | null {
  if (typeof body !== 'object' || body === null) return null
  const fields = body as Record<string, unknown>
  if (
    typeof fields.fromUserId !== 'number' ||
    typeof fields.fromNickname !== 'string' ||
    typeof fields.content !== 'string' ||
    typeof fields.sentAt !== 'string'
  ) {
    return null
  }
  return {
    fromUserId: fields.fromUserId,
    fromNickname: fields.fromNickname,
    content: fields.content,
    sentAt: fields.sentAt,
  }
}

/**
 * 가까이 있는 사람이 보낸 근접 말풍선을 받아 그 사람 머리 위에 띄운다 (useBubble이 읽는다). 섬 화면에 하나 붙인다.
 *
 * 받을 사람은 서버가 고른다 (8m 안, specs/chat.md "근접 말풍선은 서버가 대상을 고릅니다"). 화면은 거리를 따지지 않고 온 것을 그대로 띄운다.
 * 저장하지 않는 메시지라 끊긴 사이에 온 것은 다시 받을 수 없고, 다시 받을 필요도 없다 (4초 뒤 사라지는 글이다).
 * 로그아웃(stopStomp)하면 구독이 지워지므로, 연결이 다시 시작되면(idle을 벗어나면) 다시 구독한다.
 * 화면을 떠나거나 섬을 옮기면 떠 있던 말풍선을 모두 지운다 (앞 섬 사람의 말이 새 섬에 남지 않게).
 *
 * @param islandId 지금 들어가 있는 섬. 바뀌면 말풍선을 지운다
 */
export function useLocalChat(islandId: number | null): void {
  const started = useStompStatus((state) => state.status !== 'idle')

  useEffect(() => {
    if (!started) return
    return subscribe(LOCAL_CHAT_QUEUE, (body) => {
      const message = parseLocalChat(body)
      if (message !== null) showBubble(message.fromUserId, message.content)
    })
  }, [started])

  useEffect(() => clearBubbles, [islandId])
}

/**
 * 가까이 있는 사람에게 근접 말풍선을 보내고, 내 머리 위에도 띄운다. 보냈으면 true, 연결이 없거나 빈 글이면 false.
 *
 * 서버는 보낸 사람에게 돌려주지 않는다 (specs/chat.md). 그래서 여기서 내가 친 글을 그대로 내 말풍선으로 띄운다.
 * 내 화면에는 금칙어가 가려지지 않은 채 보이고, 받는 사람에게는 서버가 ***로 바꿔 보낸다.
 * 서버가 거부하면(너무 빨리 보냄 등) /user/queue/errors로 오고, 채팅창이 안내하면서 이미 띄운 내 말풍선을 지운다 (hideBubble).
 *
 * @param myUserId 내 회원 번호 (useMe().data.id). 내 아바타의 말풍선을 띄우는 데 쓴다
 */
export function sendLocalChat(islandId: number, myUserId: number, content: string): boolean {
  const text = content.trim()
  if (text === '') return false
  if (!publish(`/app/island/${islandId}/chat/local`, { content: text })) return false
  showBubble(myUserId, text)
  return true
}
