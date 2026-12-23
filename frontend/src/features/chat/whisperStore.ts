import { create } from 'zustand'
import { useSession } from '@/features/auth'

/** 주고받은 귓속말 한 줄. 저장하지 않아 서버의 id가 없다. */
export type Whisper = {
  /** 이 탭에서만 쓰는 번호. 보낸 것과 받은 것을 합쳐 순서대로 붙인다 */
  key: number
  islandId: number
  direction: 'sent' | 'received'
  /** 상대 (보냈으면 받는 사람, 받았으면 보낸 사람) */
  userId: number
  nickname: string
  content: string
  /** ISO 시각. 받은 것은 서버 시각, 보낸 것은 내 시계 */
  sentAt: string
  /**
   * 이 귓속말 바로 앞에 있던 전체 채팅의 id (없었으면 0). 전체 채팅과 섞어 그릴 자리를 정한다. 내 시계가 서버와 달라도 자리가 어긋나지 않는다.
   * 기록을 받는 중이라 모르면 null이고, 그때는 시각으로 정한다
   */
  afterMessageId: number | null
  /** 채팅창을 접어 둔 동안 받아 아직 보지 못했으면 true */
  unread: boolean
  /** 서버가 거부해 상대에게 가지 않았으면 true */
  failed: boolean
}

type WhisperState = { whispers: Whisper[] }

const EMPTY: WhisperState = { whispers: [] }

/**
 * 이 탭에서 주고받은 귓속말 (specs/chat.md "귓속말"). 서버가 저장하지 않아 다시 물을 수 없으므로 Query 캐시가 아니라 여기에 둔다
 * (말풍선의 bubbleStore와 같은 까닭). 새로고침하면 사라진다.
 *
 * 쓰기는 이 파일의 함수로만 하고, 읽는 쪽은 useWhispers와 useUnreadWhisper를 쓴다.
 */
const useWhisperStore = create<WhisperState>(() => EMPTY)

let lastKey = 0

// 로그아웃하거나 계정이 바뀌면 모두 지운다. 앞사람의 귓속말이 보이지 않게 한다. 다른 탭에서 다른 계정으로 로그인하면 이 탭은 로그아웃을
// 거치지 않고 계정만 바뀌므로, 로그인 상태가 아니라 회원 번호를 본다.
useSession.subscribe((state, previous) => {
  if (state.account !== previous.account) useWhisperStore.setState(EMPTY)
})

/** 귓속말을 넣고 그 번호(key)를 돌려준다. */
export function addWhisper(whisper: Omit<Whisper, 'key' | 'failed'>): number {
  lastKey += 1
  const added: Whisper = { ...whisper, key: lastKey, failed: false }
  useWhisperStore.setState((state) => ({ whispers: [...state.whispers, added] }))
  return added.key
}

/** 보낸 귓속말을 "가지 않음"으로 바꾸고 돌려준다. 그새 로그아웃해 지워졌으면 null. */
export function failWhisper(key: number): Whisper | null {
  const { whispers } = useWhisperStore.getState()
  const failed = whispers.find((whisper) => whisper.key === key)
  if (failed === undefined) return null
  useWhisperStore.setState({
    whispers: whispers.map((whisper) =>
      whisper === failed ? { ...whisper, failed: true } : whisper,
    ),
  })
  return failed
}

/** 채팅창을 펼쳐 이 섬에서 받은 귓속말을 보았다. */
export function markWhispersRead(islandId: number): void {
  const { whispers } = useWhisperStore.getState()
  if (!hasUnread(whispers, islandId)) return
  useWhisperStore.setState({
    whispers: whispers.map((whisper) =>
      whisper.islandId === islandId && whisper.unread ? { ...whisper, unread: false } : whisper,
    ),
  })
}

function hasUnread(whispers: Whisper[], islandId: number): boolean {
  return whispers.some((whisper) => whisper.islandId === islandId && whisper.unread)
}

/** 이 탭에서 주고받은 귓속말 전부 (오래된 것부터). 다른 섬의 것도 들어 있다. */
export function useWhispers(): Whisper[] {
  return useWhisperStore((state) => state.whispers)
}

/**
 * 채팅창을 접어 둔 동안 이 섬에서 귓속말을 받았는지. [섬 채팅] 버튼에 점을 띄우는 데 쓴다. 채팅창을 펼치면 false가 된다.
 * 섬마다 따로 센다: 옮긴 섬의 채팅창에는 앞 섬의 귓속말이 없어서, 점을 보고 펼쳐도 볼 것이 없다.
 */
export function useUnreadWhisper(islandId: number | null): boolean {
  return useWhisperStore((state) => islandId !== null && hasUnread(state.whispers, islandId))
}
