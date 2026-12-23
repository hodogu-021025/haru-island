/** 저장하지 않고 받는 사람에게만 바로 가는 말 (서버의 LocalChatEvent와 WhisperEvent). 주소마다 한 종류만 와서 type이 없고, id도 없다. */
export type UnsavedChat = {
  fromUserId: number
  /** 탈퇴했으면 "탈퇴한 사용자" */
  fromNickname: string
  /** 금칙어만 ***로 바꾼 내용 */
  content: string
  /** ISO 시각 */
  sentAt: string
}

/** 서버가 보낸 JSON에서 꺼낸다. 모양이 틀리면 null (버린다). */
export function parseUnsavedChat(body: unknown): UnsavedChat | null {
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
