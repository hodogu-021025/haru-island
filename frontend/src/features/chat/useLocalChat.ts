import { useEffect } from 'react'
import { publish, subscribe, useStompStatus } from '@/shared/ws'
import { clearBubbles, showBubble } from './bubbleStore'
import { clearTyping, hideTyping, showTyping } from './typingStore'

/** 가까이 있는 사람이 보낸 근접 말풍선이 오는 내 개인 큐 (specs/chat.md). */
const LOCAL_CHAT_QUEUE = '/user/queue/chat/local'
/** 가까이 있는 사람이 채팅을 쓰는 중인지 알리는 내 개인 큐 (specs/chat.md "쓰는 중 표시"). */
const TYPING_QUEUE = '/user/queue/chat/typing'

/** 받은 근접 말풍선 (서버의 LocalChatEvent). 이 주소로는 근접 말풍선만 와서 type이 없고, 저장하지 않아 id도 없다. */
type LocalChat = {
  fromUserId: number
  /** 탈퇴했으면 "탈퇴한 사용자" */
  fromNickname: string
  /** 금칙어만 ***로 바꾼 내용 */
  content: string
  /** ISO 시각 */
  sentAt: string
}

/** 받은 쓰는 중 알림 (서버의 TypingEvent). 무엇을 쓰는지는 오지 않는다. */
type Typing = {
  userId: number
  /** 쓰고 있으면 true, 그만 썼으면 false */
  typing: boolean
}

/** 서버가 보낸 JSON에서 근접 말풍선을 꺼낸다. 모양이 틀리면 null (버린다). */
function parseLocalChat(body: unknown): LocalChat | null {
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

/** 서버가 보낸 JSON에서 쓰는 중 알림을 꺼낸다. 모양이 틀리면 null (버린다). */
function parseTyping(body: unknown): Typing | null {
  if (typeof body !== 'object' || body === null) return null
  const fields = body as Record<string, unknown>
  if (typeof fields.userId !== 'number' || typeof fields.typing !== 'boolean') return null
  return { userId: fields.userId, typing: fields.typing }
}

/**
 * 가까이 있는 사람에게서 오는 것 두 가지를 받는다. 섬 화면에 하나 붙인다.
 * - 근접 말풍선: 보낸 사람 머리 위에 띄운다 (useBubble이 읽는다).
 * - 쓰는 중 알림: 그 사람을 쓰는 중으로 두거나 지운다 (useTyping이 읽는다).
 *
 * 받을 사람은 서버가 고른다 (8m 안, specs/chat.md "근접 말풍선은 서버가 대상을 고릅니다"). 화면은 거리를 따지지 않고 온 것을 그대로 쓴다.
 * 저장하지 않는 메시지라 끊긴 사이에 온 것은 다시 받을 수 없고, 다시 받을 필요도 없다 (말풍선은 4초, 쓰는 중 표시는 5초 뒤 사라진다).
 * 로그아웃(stopStomp)하면 구독이 지워지므로, 연결이 다시 시작되면(idle을 벗어나면) 다시 구독한다.
 * 화면을 떠나거나 섬을 옮기면 떠 있던 말풍선과 쓰는 중 표시를 모두 지운다 (앞 섬 사람의 것이 새 섬에 남지 않게).
 *
 * @param islandId 지금 들어가 있는 섬. 바뀌면 말풍선과 쓰는 중 표시를 지운다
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

  useEffect(() => {
    if (!started) return
    return subscribe(TYPING_QUEUE, (body) => {
      const event = parseTyping(body)
      if (event === null) return
      if (event.typing) showTyping(event.userId)
      else hideTyping(event.userId)
    })
  }, [started])

  useEffect(
    () => () => {
      clearBubbles()
      clearTyping()
    },
    [islandId],
  )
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
