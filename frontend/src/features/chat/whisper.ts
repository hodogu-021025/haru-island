import type { ChatMessage } from './api'
import type { Whisper } from './whisperStore'

/** 받은 귓속말이 오는 내 개인 큐 (specs/chat.md). */
export const WHISPER_QUEUE = '/user/queue/whisper'

/** 귓속말을 보내는 주소. 본문은 { toUserId, content }. */
export function whisperDestination(islandId: number): string {
  return `/app/island/${islandId}/whisper`
}

/** 받은 귓속말 (서버의 WhisperEvent). 이 주소로는 귓속말만 와서 type이 없고, 저장하지 않아 id도 없다. */
export type WhisperMessage = {
  fromUserId: number
  fromNickname: string
  /** 금칙어만 ***로 바꾼 내용 */
  content: string
  /** ISO 시각 */
  sentAt: string
}

/** 서버가 보낸 JSON에서 귓속말을 꺼낸다. 모양이 틀리면 null (버린다). */
export function parseWhisper(body: unknown): WhisperMessage | null {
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

/** 지금 이 섬에 접속해 있는 다른 사람. */
export type PresentPerson = { userId: number; nickname: string }

/** 적은 닉네임과 똑같은 사람. 서버의 닉네임처럼 앞뒤 빈칸을 빼고 NFC로 맞춰 견준다. */
export function findRecipient(people: PresentPerson[], name: string): PresentPerson | null {
  const wanted = name.trim().normalize('NFC')
  return people.find((person) => person.nickname === wanted) ?? null
}

export type TimelineEntry =
  { kind: 'message'; message: ChatMessage } | { kind: 'whisper'; whisper: Whisper }

/** 전체 채팅 목록 사이에 귓속말을 주고받은 자리대로 끼운다. 둘 다 오래된 것부터 들어 있어야 한다. */
export function chatTimeline(messages: ChatMessage[], whispers: Whisper[]): TimelineEntry[] {
  const entries: TimelineEntry[] = []
  const rest = [...whispers]
  for (const message of messages) {
    while (rest[0] !== undefined && comesBefore(rest[0], message)) {
      entries.push({ kind: 'whisper', whisper: rest[0] })
      rest.shift()
    }
    entries.push({ kind: 'message', message })
  }
  for (const whisper of rest) entries.push({ kind: 'whisper', whisper })
  return entries
}

function comesBefore(whisper: Whisper, message: ChatMessage): boolean {
  return whisper.afterMessageId === null
    ? Date.parse(whisper.sentAt) < Date.parse(message.sentAt)
    : message.id > whisper.afterMessageId
}
