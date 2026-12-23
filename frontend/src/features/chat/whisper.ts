import type { ChatMessage } from './api'
import type { Whisper } from './whisperStore'

/** 받은 귓속말이 오는 내 개인 큐 (specs/chat.md). */
export const WHISPER_QUEUE = '/user/queue/whisper'

/** 귓속말을 보내는 주소. 본문은 { toUserId, content }. */
export function whisperDestination(islandId: number): string {
  return `/app/island/${islandId}/whisper`
}

/** 지금 이 섬에 접속해 있는 다른 사람. */
export type PresentPerson = { userId: number; nickname: string }

/** 닉네임을 견줄 때의 모양. 서버가 앞뒤 빈칸을 빼고 NFC로 저장하고, 대소문자만 다른 닉네임은 둘 수 없으므로 대소문자도 가리지 않는다. */
function nicknameKey(name: string): string {
  return name.trim().normalize('NFC').toLowerCase()
}

/** 적은 닉네임의 사람. */
export function findRecipient(people: PresentPerson[], name: string): PresentPerson | null {
  const wanted = nicknameKey(name)
  return people.find((person) => nicknameKey(person.nickname) === wanted) ?? null
}

/** 적은 글자가 닉네임에 든 사람들. 아무것도 적지 않았으면 모두. */
export function findCandidates(people: PresentPerson[], name: string): PresentPerson[] {
  const wanted = nicknameKey(name)
  return people.filter((person) => nicknameKey(person.nickname).includes(wanted))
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
