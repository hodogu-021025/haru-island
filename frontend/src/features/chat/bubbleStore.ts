import { create } from 'zustand'

/** 말풍선을 띄워 두는 시간 (specs/chat.md "약 4초 동안만 마운트"). */
export const BUBBLE_DURATION_MS = 4000

type BubbleState = {
  /** userId → 지금 떠 있는 말풍선의 글. 떠 있지 않으면 키가 없다 */
  bubbles: Record<number, string>
}

/**
 * 아바타 머리 위에 지금 떠 있는 말풍선 (specs/chat.md "말풍선·이름표 렌더링 성능"). WebSocket으로 바뀌는 화면 상태라 Zustand에 둔다.
 * 저장하지 않는 메시지라 서버에 다시 물을 수 없어서 Query 캐시가 아니라 여기에 둔다.
 *
 * 쓰기는 showBubble·hideBubble·clearBubbles로만 하고, 그리는 쪽은 useBubble로 자기 것만 읽는다.
 */
const useBubbleStore = create<BubbleState>(() => ({ bubbles: {} }))

/** userId → 말풍선을 지울 예약. 화면 상태가 아니라서 스토어 밖에 둔다. */
const timers = new Map<number, number>()

/** 그 사람의 말풍선을 지울 예약이 있으면 취소한다. */
function cancelTimer(userId: number): void {
  const reserved = timers.get(userId)
  if (reserved !== undefined) window.clearTimeout(reserved)
  timers.delete(userId)
}

/**
 * 그 사람의 말풍선을 바로 지운다. 4초가 지나면 저절로 불리고, [근처]로 보낸 내 말을 서버가 거부했을 때 채팅창도 부른다
 * (그대로 두면 다른 사람에게 간 것처럼 보인다).
 */
export function hideBubble(userId: number): void {
  cancelTimer(userId)
  useBubbleStore.setState((state) => ({
    bubbles: Object.fromEntries(
      Object.entries(state.bubbles).filter(([id]) => Number(id) !== userId),
    ),
  }))
}

/**
 * 그 사람 머리 위에 말풍선을 띄우고, BUBBLE_DURATION_MS 뒤에 지운다.
 * 떠 있는 동안 또 말하면 글을 바꾸고 시간을 처음부터 다시 센다.
 */
export function showBubble(userId: number, text: string): void {
  cancelTimer(userId)
  useBubbleStore.setState((state) => ({ bubbles: { ...state.bubbles, [userId]: text } }))
  timers.set(
    userId,
    window.setTimeout(() => hideBubble(userId), BUBBLE_DURATION_MS),
  )
}

/** 떠 있는 말풍선을 모두 지운다. 섬 화면을 떠나거나 섬을 옮길 때 부른다. */
export function clearBubbles(): void {
  for (const reserved of timers.values()) window.clearTimeout(reserved)
  timers.clear()
  useBubbleStore.setState({ bubbles: {} })
}

/**
 * 그 사람 머리 위에 지금 띄울 글. 없으면 null이고, 그때는 말풍선(<Html>)을 아예 그리지 않는다.
 *
 * 아바타마다 자기 번호로 부른다. 다른 사람의 말풍선이 바뀌어도 이 아바타는 다시 그려지지 않는다
 * (specs/chat.md "말풍선 상태는 아바타별로 Zustand selector로 구독").
 *
 * 예: const text = useBubble(userId)
 *     {text !== null && <Html>{text}</Html>}
 *
 * @param userId 아바타의 회원 번호. 아직 모르면 null
 */
export function useBubble(userId: number | null): string | null {
  return useBubbleStore((state) => (userId === null ? null : (state.bubbles[userId] ?? null)))
}
