import { create } from 'zustand'

/**
 * 마지막 알림 뒤 이 시간 동안 소식이 없으면 쓰는 중 표시를 지운다 (specs/chat.md "쓰는 중 표시").
 * 쓰는 쪽은 쓰는 동안 3초마다 다시 알리므로(ChatPanel의 TYPING_RESEND_MS), 알림 하나가 늦거나 빠져도 표시가 깜빡이지 않는다.
 */
const TYPING_TIMEOUT_MS = 5000

type TypingState = {
  /** userId → 지금 쓰는 중. 쓰는 중이 아니면 키가 없다 */
  typing: Record<number, true>
}

/**
 * 지금 채팅을 쓰고 있는 사람 (specs/chat.md "쓰는 중 표시"). 아바타 머리 위의 "• • •"가 이것을 읽는다.
 * 말풍선(bubbleStore)과 같은 까닭으로 Zustand에 둔다: WebSocket으로 바뀌는 화면 상태이고, 저장하지 않는 알림이라 서버에 다시 물을 수 없다.
 *
 * "그만 썼다"는 알림은 오지 않을 수 있다. 서버는 호출 횟수를 넘은 알림을 알리지 않고 버리고, 연결이 끊기거나 탭을 닫으면 보내지 못하며,
 * 쓰는 사람이 멀어지면 받는 사람에서 빠진다. 그래서 그 알림을 기다리지 않고 TYPING_TIMEOUT_MS 동안 소식이 없으면 스스로 지운다.
 *
 * 쓰기는 showTyping·hideTyping·clearTyping으로만 하고, 그리는 쪽은 useTyping으로 자기 것만 읽는다.
 */
const useTypingStore = create<TypingState>(() => ({ typing: {} }))

/** userId → 표시를 지울 예약. 화면 상태가 아니라서 스토어 밖에 둔다. */
const timers = new Map<number, number>()

/** 그 사람의 표시를 지울 예약이 있으면 취소한다. */
function cancelTimer(userId: number): void {
  const reserved = timers.get(userId)
  if (reserved !== undefined) window.clearTimeout(reserved)
  timers.delete(userId)
}

/** 그 사람의 쓰는 중 표시를 바로 지운다. "그만 썼다"는 알림을 받았을 때와 TYPING_TIMEOUT_MS가 지났을 때 불린다. */
export function hideTyping(userId: number): void {
  cancelTimer(userId)
  // 이미 없으면 스토어를 건드리지 않는다. 건드리면 읽는 쪽이 모두 다시 확인한다.
  if (!(userId in useTypingStore.getState().typing)) return
  useTypingStore.setState((state) => ({
    typing: Object.fromEntries(
      Object.entries(state.typing).filter(([id]) => Number(id) !== userId),
    ),
  }))
}

/**
 * 그 사람을 쓰는 중으로 두고, TYPING_TIMEOUT_MS 뒤에 지운다. 쓰는 동안 다시 불리면 시간을 처음부터 다시 센다.
 * 가까이 있는 사람의 알림을 받았을 때(useLocalChat)와, 내가 쓰는 동안 채팅창이 부른다(ChatPanel. 서버는 쓰는 사람에게 돌려주지 않는다).
 */
export function showTyping(userId: number): void {
  cancelTimer(userId)
  if (!(userId in useTypingStore.getState().typing)) {
    useTypingStore.setState((state) => ({ typing: { ...state.typing, [userId]: true } }))
  }
  timers.set(
    userId,
    window.setTimeout(() => hideTyping(userId), TYPING_TIMEOUT_MS),
  )
}

/** 쓰는 중 표시를 모두 지운다. 섬 화면을 떠나거나 섬을 옮길 때 부른다. */
export function clearTyping(): void {
  for (const reserved of timers.values()) window.clearTimeout(reserved)
  timers.clear()
  useTypingStore.setState({ typing: {} })
}

/**
 * 그 사람이 지금 채팅을 쓰고 있는지. 아바타 머리 위에 "• • •"를 띄울지 정하는 데 쓴다.
 *
 * 아바타마다 자기 번호로 부른다. 다른 사람이 쓰기 시작하거나 멈춰도 이 아바타는 다시 그려지지 않는다 (useBubble과 같은 방식).
 * 내 아바타도 같은 방법으로 읽는다. 내 것은 서버를 거치지 않고 채팅창이 바로 켜고 끈다.
 *
 * 예: const typing = useTyping(userId)
 *
 * @param userId 아바타의 회원 번호. 아직 모르면 null (false를 돌려준다)
 */
export function useTyping(userId: number | null): boolean {
  return useTypingStore((state) => userId !== null && userId in state.typing)
}
