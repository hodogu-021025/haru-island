import {
  useEffect,
  useEffectEvent,
  useRef,
  useState,
  type KeyboardEvent,
  type SubmitEvent,
} from 'react'
import { useMe } from '@/features/auth'
import { HaruLoader } from '@/shared/ui'
import { publish, subscribe, useStompStatus } from '@/shared/ws'
import type { ChatMessage } from './api'
import { NicknameButton } from './NicknameButton'
import { useChatMessages } from './queries'
import { ReportDialog, type ReportTarget } from './ReportDialog'
import { useChatLive } from './useChatLive'
import { hideBubble } from './bubbleStore'
import { hideTyping, showTyping } from './typingStore'
import { sendLocalChat } from './useLocalChat'
import {
  chatTimeline,
  findCandidates,
  findRecipient,
  whisperDestination,
  WHISPER_QUEUE,
  type PresentPerson,
} from './whisper'
import { parseUnsavedChat } from './unsavedChat'
import { WhisperRecipient } from './WhisperRecipient'
import {
  addWhisper,
  failWhisper,
  markWhispersRead,
  useWhispers,
  type Whisper,
} from './whisperStore'
import styles from './ChatPanel.module.css'

/** 서버의 글자 수 제한과 같다 (ChatMessage.CONTENT_MAX_LENGTH). */
const MAX_LENGTH = 200
const ERROR_QUEUE = '/user/queue/errors'
/**
 * 보낸 뒤 이 시간 안에 온 에러만 내 보내기가 거부된 것으로 본다.
 * 에러에는 무엇이 거부됐는지가 없고({ code, message }), 같은 큐로 좌표·입장 거부도 온다.
 */
const REJECT_WINDOW_MS = 5000
/**
 * 너무 빨리 보내서 거부되면 이 시간 동안 입력을 잠근다. 서버 한도(10초에 10개, application.yml rate-limit chat)와
 * 같은 길이라, 풀렸을 때는 서버 한도도 지나 있다. 풀렸는데 또 거부되는 일이 없다.
 */
const COOLDOWN_MS = 10_000
/**
 * 쓰는 동안 이 간격으로 "쓰는 중"을 다시 알린다 (specs/chat.md "쓰는 중 표시"). 받는 쪽은 5초 동안 소식이 없으면 표시를
 * 지우므로(typingStore의 TYPING_TIMEOUT_MS) 그보다 짧아야 하고, 알림 하나가 늦어도 표시가 꺼지지 않게 2초의 틈을 둔다.
 * 글자마다 보내지 않는다: 서버 한도(10초에 20회, application.yml rate-limit chat-typing)에 닿지 않게 한다.
 */
const TYPING_RESEND_MS = 3000
/** 맨 아래에서 이만큼 안쪽이면 맨 아래를 보고 있는 것으로 친다. */
const STICK_DISTANCE_PX = 40
const SEND_FAILED = '보내지 못했습니다'
const TOO_FAST = '너무 빨리 보내고 있습니다. 10초 뒤에 다시 쓸 수 있습니다'
const TIME = new Intl.DateTimeFormat('ko-KR', { timeStyle: 'short' })

/** 누구에게 보낼지. all은 섬 전체(저장됨), local은 가까이 있는 사람에게만 말풍선으로, whisper는 한 사람에게만 (둘 다 저장 안 됨). */
type SendMode = 'all' | 'local' | 'whisper'

/** 보낼 곳 버튼의 글자와 읽어 줄 말, 입력칸의 이름과 안내, 누르면 바뀔 곳. */
const MODES: Record<
  SendMode,
  { label: string; hint: string; inputLabel: string; placeholder: string; next: SendMode }
> = {
  all: {
    label: '전체',
    hint: '지금 전체에게 보냄. 누르면 가까이 있는 사람에게만',
    inputLabel: '채팅 메시지',
    placeholder: '메시지 입력',
    next: 'local',
  },
  local: {
    label: '근처',
    hint: '지금 가까이 있는 사람에게만 보냄. 누르면 한 사람에게 귓속말',
    inputLabel: '근접 말풍선',
    placeholder: '가까이 있는 사람에게',
    next: 'whisper',
  },
  whisper: {
    label: '귓속말',
    hint: '지금 한 사람에게 귓속말. 누르면 전체에게',
    inputLabel: '귓속말',
    placeholder: '내용 입력',
    next: 'all',
  },
}

/** 보낸 채팅 하나. 거부에는 무엇을 거부했는지가 없어서, 어느 것이 거부됐는지 짚는 데 쓴다. */
type Sent = {
  /** 보낸 시각 (Date.now()) */
  at: number
  /** 귓속말이면 목록의 번호 (Whisper.key), 아니면 null */
  whisperKey: number | null
}

/** 받지 않았을 때. 매 렌더 새 배열을 만들지 않게 하나를 둔다. */
const NOBODY: PresentPerson[] = []

/** 받는 사람이 이 섬에 없다. 보내기 전에 알았을 때와 서버가 알려 줬을 때 같은 말로 알린다. */
function notHere(nickname: string): string {
  return `${nickname}님은 지금 이 섬에 없어요`
}

/** `/user/queue/errors`의 에러 코드. 모양이 다르면 null. */
function parseErrorCode(body: unknown): string | null {
  if (typeof body !== 'object' || body === null) return null
  const code = (body as Record<string, unknown>).code
  return typeof code === 'string' ? code : null
}

/**
 * 섬의 전체 채팅창 (specs/chat.md). 3D 섬 화면에 붙인다: <ChatPanel islandId={지금 섬} className={크기} visible={펼쳤는지} />
 * 키보드로도 여닫으려면: <ChatPanel ... focusRequest={Enter로 열 때마다 +1} onClose={접기} />
 *
 * - 기록(최근 50개)을 불러오고, 그 뒤로는 실시간으로 받는다 (useChatLive). 둘 다 같은 캐시라 화면은 구분하지 않는다.
 * - 내가 보낸 메시지도 서버가 섬 채널로 돌려준 것을 그린다. 보내자마자 미리 그리지 않는다 (금칙어가 ***로 바뀌어 온다).
 * - 입력칸 왼쪽 버튼으로 [전체] → [근처] → [귓속말]을 오간다. [근처]는 가까이 있는 사람에게만 말풍선으로 보낸다 (sendLocalChat).
 *   저장하지 않는 메시지라 목록에는 남지 않고, 아바타 머리 위에만 뜬다 (useBubble).
 * - [귓속말]은 입력칸 위에 받는 사람 칸이 뜨고(WhisperRecipient), 지금 이 섬에 있는 한 사람에게만 간다. 목록에서 다른 사람의 닉네임을 눌러
 *   (마우스 오른쪽 버튼도 됨) 시작할 수도 있다(NicknameButton). 주고받은 귓속말은 저장되지 않아 이 탭에만 있고(whisperStore), 목록에 다른
 *   색으로 섞어 그린다. 서버가 거부하면 그 줄에 "전달되지 않았어요"를 붙인다.
 * - 다른 사람의 메시지에는 [신고]가 붙는다 (ReportDialog). 내 메시지와 관리자가 가린 메시지에는 없다.
 *   자기 자신은 신고할 수 없고(서버가 거부), 가린 메시지는 이미 처리된 것이다.
 * - 보내지 못하면 "보내지 못했습니다"를 알린다 (specs/errors.md). 연결이 없을 때와 서버가 거부했을 때 모두. 안내는 다시 쓰기
 *   시작하면 지운다. [근처]로 보낸 말이 거부되면 이미 띄운 내 말풍선도 지운다 (다른 사람에게 간 것처럼 보이지 않게).
 * - 섬을 옮기면 쓰던 글과 안내를 비운다. 접어 둔(visible=false) 동안 온 메시지는 펼칠 때 맨 아래로 내린다 (맨 아래를 보고 있었으면).
 * - 너무 빨리 보내서 거부되면(TOO_MANY_REQUESTS) 10초 동안 입력을 잠갔다가 풀고, 안내도 그때 지운다.
 *   전체 채팅과 근접 말풍선, 귓속말은 서버에서 같은 한도를 나눠 쓴다.
 * - 맨 아래를 보고 있을 때만 새 메시지를 따라 내려간다. 위로 올려 읽는 중이면 그대로 둔다.
 * - 입력칸에 쓰는 동안 아바타는 움직이지 않는다 (world의 isTyping이 입력칸의 키를 거른다).
 * - 키보드로 여닫을 수 있게 두 가지를 받는다 (둘 다 안 주면 하지 않는다). 여닫는 것 자체는 부르는 쪽(섬 화면)이 한다.
 *   - focusRequest가 바뀌면 입력칸에 초점을 준다. 잠겨 있으면 풀릴 때 준다.
 *   - 빈 입력칸에서 Enter를 누르면 초점을 빼고 onClose를 부른다. 한글을 조합하는 중이거나 누르고 있어 반복되는 Enter는 뺀다.
 * - 입력칸에서 Esc를 누르면 초점만 뺀다. 채팅창과 쓰던 글은 그대로 둔다 (쓰던 글이 있어도 바로 걸을 수 있게).
 * - 쓰는 동안 가까이 있는 사람에게 "쓰는 중"을 알린다 (아바타 머리 위의 "• • •", useTyping). 입력칸에 글이 있고 초점이 있을 때만
 *   쓰는 중이다. 쓰기 시작할 때 한 번, 쓰는 동안 3초마다 다시 알리고, 보내거나 다 지우거나 초점이 빠지거나(Esc 포함) 채팅창을
 *   접거나 섬을 옮기면 바로 "그만 씀"을 알린다. 내 표시는 서버가 돌려주지 않으므로 여기서 바로 켜고 끈다. 귓속말을 쓰는 동안에는
 *   알리지 않는다.
 * - 보낼 때마다 onSend를 부른다 (섬 화면이 채팅 안내를 거두는 데 쓴다). 보내지 못했으면 부르지 않는다.
 *
 * @param islandId 지금 들어가 있는 섬. null이면 섬 번호를 받는 중이라 아무것도 부르지 않는다
 */
export function ChatPanel({
  islandId,
  people = NOBODY,
  className,
  visible = true,
  focusRequest,
  onClose,
  onSend,
}: {
  islandId: number | null
  /** 지금 이 섬에 접속해 있는 다른 사람들 (나는 뺀다). 귓속말 받을 사람을 고르는 데 쓴다 */
  people?: PresentPerson[]
  /** 크기를 정하는 쪽(섬 화면)이 주는 클래스. 주면 기본 크기(360×320) 대신 그 클래스의 크기를 쓴다 */
  className?: string
  /** 부르는 쪽이 채팅창을 숨겨 두었으면(접음) false. 다시 보일 때 맨 아래로 내린다 */
  visible?: boolean
  /**
   * 값이 바뀔 때마다 입력칸에 초점을 준다 (처음 그릴 때는 주지 않는다). 키보드(Enter)로 채팅창을 열 때만 바꾼다.
   * 버튼으로 열 때는 그대로 두어, 휴대폰에서 자판이 올라와 화면을 가리지 않게 한다
   */
  focusRequest?: number
  /** 빈 입력칸에서 Enter를 누르면 부른다 (채팅창을 접어 달라는 뜻). 안 주면 빈 칸의 Enter는 아무 일도 하지 않는다 */
  onClose?: () => void
  /** 채팅을 보낼 때마다 부른다 ([전체]·[근처]·[귓속말] 모두) */
  onSend?: () => void
}) {
  const myUserId = useMe().data?.id ?? null
  const messages = useChatMessages(islandId)
  useChatLive(islandId)
  const started = useStompStatus((state) => state.status !== 'idle')
  const connected = useStompStatus((state) => state.status === 'connected')
  const [draft, setDraft] = useState('')
  const [mode, setMode] = useState<SendMode>('all')
  // 귓속말 받을 사람 칸에 적은 닉네임. 그 사람이 섬을 나가도 지우지 않아, 돌아오면 이어서 보낼 수 있다.
  const [recipientName, setRecipientName] = useState('')
  const recipient = findRecipient(people, recipientName)
  const whispers = useWhispers().filter((whisper) => whisper.islandId === islandId)
  const [notice, setNotice] = useState<string | null>(null)
  const [locked, setLocked] = useState(false)
  // 입력칸에 초점이 있는지. 쓰는 중인지 가리는 데 쓴다.
  const [focused, setFocused] = useState(false)
  const [reportTarget, setReportTarget] = useState<ReportTarget | null>(null)
  const lastSentAtRef = useRef(0)
  // 마지막으로 [근처]로 보낸 시각. 그 뒤 REJECT_WINDOW_MS 안에 거부가 오면 이미 띄운 내 말풍선도 지운다.
  // 마지막으로 보낸 곳만 보면 [근처] 다음 바로 [전체]를 보냈을 때 [근처]의 늦은 거부를 놓친다.
  const lastLocalSentAtRef = useRef(0)
  // REJECT_WINDOW_MS 안에 보냈고 아직 거부되지 않은 것들 (오래된 것부터). 거부가 오면 뒤에서부터 하나씩 짚는다: 한도에 걸리면 그 뒤로 보낸 것이
  // 모두 거부되므로 거부 수만큼 뒤에서 세면 맞는다. 짚은 것이 귓속말이면 "전달되지 않았어요"로 바꾼다.
  const sentRef = useRef<Sent[]>([])
  // 잠기기 직전에 입력칸에 초점이 있었는지. 있었을 때만 풀릴 때 돌려준다.
  const refocusOnUnlockRef = useRef(false)
  const listRef = useRef<HTMLOListElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const recipientRef = useRef<HTMLInputElement>(null)
  const stickRef = useRef(true)
  const unlockTimerRef = useRef<number | null>(null)
  const wasLockedRef = useRef(false)

  // 섬을 옮기면 쓰던 글과 안내를 비운다: 앞 섬에 쓰던 말이 새 섬으로 나가지 않게 한다. 10초 잠금은 서버가 사람 단위로 세므로 둔다.
  const [shownIsland, setShownIsland] = useState(islandId)
  if (shownIsland !== islandId) {
    setShownIsland(islandId)
    setDraft('')
    setRecipientName('')
    setNotice(null)
  }

  // 입력칸이 꺼지거나(잠금) 숨겨지면(접음) 브라우저가 초점을 거두면서도 blur를 알리지 않을 수 있다. 그때는 여기서 내린다.
  // 그대로 두면 다시 켜지거나 펼쳤을 때, 초점이 없는데도 쓰는 중으로 알린다.
  if (focused && (locked || !visible)) setFocused(false)

  // 쓰는 중: 입력칸에 글이 있고 초점이 있다. 빈칸만 있는 것은 글로 치지 않는다 ([보내기]가 꺼지는 것과 같은 기준).
  // 귓속말은 알리지 않는다. 가까이 있는 모두에게 보이는 표시라, 몰래 쓰고 있다는 것이 드러난다.
  const typing =
    mode !== 'whisper' &&
    islandId !== null &&
    myUserId !== null &&
    visible &&
    focused &&
    !locked &&
    draft.trim() !== ''

  // 쓰기 시작하면 알리고, 쓰는 동안 TYPING_RESEND_MS마다 다시 알린다. 그만 쓰면(정리 함수) 바로 "그만 씀"을 알린다.
  // 보내기·다 지우기·초점 빠짐·접기·섬 이동·화면 떠남이 모두 typing을 false로 만들거나 이 Effect를 정리하므로 여기 한 곳에서 끝난다.
  // 서버는 한도를 넘거나 섬에 없으면 알리지 않고 버린다 (에러 큐로 오지 않아 아래 onError의 "보낸 채팅이 거부됨"과 섞이지 않는다).
  useEffect(() => {
    if (!typing || islandId === null || myUserId === null) return
    const destination = `/app/island/${islandId}/typing`
    const announce = () => {
      showTyping(myUserId)
      publish(destination, { typing: true })
    }
    announce()
    const timer = window.setInterval(announce, TYPING_RESEND_MS)
    return () => {
      window.clearInterval(timer)
      hideTyping(myUserId)
      publish(destination, { typing: false })
    }
  }, [typing, islandId, myUserId])

  const items = messages.data
  const lastId = items?.[items.length - 1]?.id
  const lastWhisperKey = whispers.at(-1)?.key
  // 지금 넣는 귓속말의 자리 (Whisper.afterMessageId). 기록을 받는 중이면(다시 연결해 끊긴 사이의 것을 받을 때도) 모른다.
  const afterMessageId = items === undefined || messages.isFetching ? null : (lastId ?? 0)

  // 새 섬의 목록은 맨 아래부터 따라간다. 앞 섬에서 위로 올려 읽던 상태가 남으면 새 섬 목록이 내려가지 않는다.
  useEffect(() => {
    stickRef.current = true
  }, [islandId])

  useEffect(() => {
    const list = listRef.current
    if (list && stickRef.current) list.scrollTop = list.scrollHeight
  }, [lastId, lastWhisperKey])

  // 받는 사람 칸이나 안내가 뜨면 목록이 줄어든다. 맨 아래를 보고 있었으면 마지막 메시지가 가려지지 않게 다시 내린다.
  useEffect(() => {
    const list = listRef.current
    if (!list) return
    const observer = new ResizeObserver(() => {
      if (stickRef.current) list.scrollTop = list.scrollHeight
    })
    observer.observe(list)
    return () => observer.disconnect()
  }, [])

  // 접어 둔(숨긴) 동안에는 목록의 높이가 0이라 위의 내려가기가 듣지 않는다. 다시 보이면 맨 아래로 내린다.
  useEffect(() => {
    const list = listRef.current
    if (visible && list && stickRef.current) list.scrollTop = list.scrollHeight
  }, [visible])

  useEffect(() => {
    if (visible && islandId !== null) markWhispersRead(islandId)
  }, [visible, islandId])

  const onWhisper = useEffectEvent((body: unknown) => {
    const message = parseUnsavedChat(body)
    if (message === null || islandId === null) return
    addWhisper({
      islandId,
      direction: 'received',
      userId: message.fromUserId,
      nickname: message.fromNickname,
      content: message.content,
      sentAt: message.sentAt,
      afterMessageId,
      unread: !visible,
    })
  })
  useEffect(() => {
    if (!started) return
    return subscribe(WHISPER_QUEUE, (body) => onWhisper(body))
  }, [started])

  // 잠기면 입력칸이 꺼져 초점을 잃는다. 잠기기 전에 쓰고 있었으면 풀릴 때 돌려준다.
  // 다만 잠긴 동안 키를 누르거나 화면을 눌렀으면(섬에서 걷기 등) 두어서, 걷던 키가 입력칸에 써지지 않게 한다. 걷는 동안에도 초점은
  // 페이지 본문에 있어서 초점만으로는 가릴 수 없다.
  // 내려가는 길(capture)에서 듣는다: window에 먼저 등록된 다른 리스너보다도 먼저 불린다. 섬 화면이 Enter를 듣고 채팅창을 열면
  // (focusRequest가 바뀜) 아래 focusInput이 "풀릴 때 초점 주기"를 켜는데, 올라가는 길에서 들으면 섬 화면의 리스너가 먼저 등록돼
  // 있어 그 Enter가 "켬 → 여기서 지움" 순서가 되고, 풀린 뒤 초점이 가지 않는다. 먼저 지우고 그 뒤에 켜지게 한다.
  useEffect(() => {
    if (!locked) return
    const keepFocusWhereItIs = () => {
      refocusOnUnlockRef.current = false
    }
    window.addEventListener('keydown', keepFocusWhereItIs, { capture: true })
    window.addEventListener('pointerdown', keepFocusWhereItIs, { capture: true })
    return () => {
      window.removeEventListener('keydown', keepFocusWhereItIs, { capture: true })
      window.removeEventListener('pointerdown', keepFocusWhereItIs, { capture: true })
    }
  }, [locked])

  useEffect(() => {
    if (!locked && wasLockedRef.current && refocusOnUnlockRef.current) {
      const active = document.activeElement
      if (active === null || active === document.body) inputRef.current?.focus()
    }
    wasLockedRef.current = locked
  }, [locked])

  // 부르는 쪽이 키보드로 채팅창을 열면 focusRequest가 바뀐다. 그때 입력칸에 초점을 준다.
  // 잠겨 있으면 입력칸이 꺼져 있어 초점을 줄 수 없다. 쓰려던 것이므로 풀릴 때 돌려주게 표시해 둔다 (그사이 걸으면 위에서 지운다).
  const focusInput = () => {
    if (locked) {
      refocusOnUnlockRef.current = true
      return
    }
    inputRef.current?.focus()
  }
  const onFocusRequest = useEffectEvent(focusInput)
  const lastFocusRequestRef = useRef(focusRequest)
  useEffect(() => {
    if (focusRequest === lastFocusRequestRef.current) return
    lastFocusRequestRef.current = focusRequest
    onFocusRequest()
  }, [focusRequest])

  // 화면이 사라지면 잠금 풀기 예약도 지운다.
  useEffect(
    () => () => {
      if (unlockTimerRef.current !== null) window.clearTimeout(unlockTimerRef.current)
    },
    [],
  )

  // 서버는 보내기를 거부해도 연결을 끊지 않고 에러 큐로 알린다 (specs/chat.md).
  // Effect Event라 구독은 연결이 시작될 때 한 번만 걸고, 받을 때마다 그때의 내 번호를 읽는다.
  const onError = useEffectEvent((body: unknown) => {
    const code = parseErrorCode(body)
    if (code === null || Date.now() - lastSentAtRef.current > REJECT_WINDOW_MS) return
    const recent = sentRef.current.filter((sent) => Date.now() - sent.at <= REJECT_WINDOW_MS)
    // 받는 사람이 이 섬에 없으면 NOT_FOUND다. 전체 채팅과 근접 말풍선은 받는 사람이 없어, 그사이 보냈어도 귓속말을 짚는다.
    const rejected =
      code === 'NOT_FOUND'
        ? recent.findLast((sent) => sent.whisperKey !== null)
        : recent[recent.length - 1]
    sentRef.current = recent.filter((sent) => sent !== rejected)
    const whisperKey = rejected?.whisperKey ?? null
    const whisper = whisperKey === null ? null : failWhisper(whisperKey)
    if (code === 'NOT_FOUND' && whisper !== null) {
      setNotice(notHere(whisper.nickname))
      return
    }
    if (myUserId !== null && Date.now() - lastLocalSentAtRef.current <= REJECT_WINDOW_MS) {
      hideBubble(myUserId)
    }
    if (code !== 'TOO_MANY_REQUESTS') {
      setNotice(SEND_FAILED)
      return
    }
    // 연달아 거부되면(한꺼번에 여러 개를 보냈을 때) 마지막 거부부터 다시 센다.
    setNotice(TOO_FAST)
    refocusOnUnlockRef.current = document.activeElement === inputRef.current
    setLocked(true)
    if (unlockTimerRef.current !== null) window.clearTimeout(unlockTimerRef.current)
    unlockTimerRef.current = window.setTimeout(() => {
      unlockTimerRef.current = null
      setLocked(false)
      setNotice(null)
    }, COOLDOWN_MS)
  })

  useEffect(() => {
    if (!started) return
    return subscribe(ERROR_QUEUE, (body) => onError(body))
  }, [started])

  const onScroll = () => {
    const list = listRef.current
    if (!list) return
    stickRef.current = list.scrollHeight - list.scrollTop - list.clientHeight < STICK_DISTANCE_PX
  }

  const changeDraft = (value: string) => {
    setDraft(value)
    setNotice(null)
  }

  // 잠긴 동안에도 받는 사람과 보낼 곳은 바꿀 수 있다. 그때 "너무 빨리…" 안내까지 지우면 입력칸이 왜 꺼져 있는지 알 수 없다.
  const changeRecipient = (name: string) => {
    setRecipientName(name)
    if (!locked) setNotice(null)
  }

  const changeMode = (next: SendMode) => {
    setMode(next)
    if (!locked) setNotice(null)
  }

  /** 목록에서 닉네임의 [귓속말]을 골랐다. 받는 사람을 채우고 바로 쓸 수 있게 한다. */
  const startWhisper = (nickname: string) => {
    setMode('whisper')
    changeRecipient(nickname)
    focusInput()
  }

  /** 지금 고른 곳으로 보낸다. 연결이 없으면 false. */
  const sendTo = (island: number, me: number, content: string): boolean => {
    if (mode === 'local') return sendLocalChat(island, me, content)
    if (mode === 'all') return publish(`/app/island/${island}/chat`, { content })
    return (
      recipient !== null &&
      publish(whisperDestination(island), { toUserId: recipient.userId, content })
    )
  }

  /** 보낸 귓속말을 목록에 넣고 번호를 돌려준다. 서버가 돌려주지 않으므로 친 글을 그대로 넣는다. */
  const showSentWhisper = (island: number, to: PresentPerson, content: string): number =>
    addWhisper({
      islandId: island,
      direction: 'sent',
      userId: to.userId,
      nickname: to.nickname,
      content,
      sentAt: new Date().toISOString(),
      afterMessageId,
      unread: false,
    })

  const send = (event: SubmitEvent<HTMLFormElement>) => {
    event.preventDefault()
    const content = draft.trim()
    if (content === '' || islandId === null || myUserId === null || locked) return
    if (mode === 'whisper' && recipient === null) {
      // 닉네임을 일부만 적었으면 없는 것이 아니라 아직 고르지 않은 것이다.
      const name = recipientName.trim()
      const chosen = name !== '' && findCandidates(people, name).length === 0
      setNotice(chosen ? notHere(name) : '귓속말을 받을 사람을 골라 주세요')
      recipientRef.current?.focus()
      return
    }
    if (!sendTo(islandId, myUserId, content)) {
      setNotice(SEND_FAILED)
      return
    }
    lastSentAtRef.current = Date.now()
    const whisperKey =
      mode === 'whisper' && recipient !== null
        ? showSentWhisper(islandId, recipient, content)
        : null
    sentRef.current = [
      ...sentRef.current.filter((sent) => Date.now() - sent.at <= REJECT_WINDOW_MS),
      { at: lastSentAtRef.current, whisperKey },
    ]
    if (mode === 'local') lastLocalSentAtRef.current = lastSentAtRef.current
    stickRef.current = true
    setNotice(null)
    setDraft('')
    onSend?.()
  }

  // 입력칸에서 나가는 두 가지 키. 초점이 입력칸에 남으면 섬 화면이 방향키를 글쓰기로 보고 걷지 않는다 (world의 isTyping).
  // - Esc: 초점만 뺀다. 채팅창과 쓰던 글은 그대로 둔다.
  // - 빈 칸의 Enter: 초점을 빼고 채팅창을 접어 달라고 알린다.
  //   빈 칸이면 [보내기]가 꺼져 있어 브라우저가 폼을 보내지 않는다 (onSubmit이 오지 않는다). 그래서 입력칸에서 따로 받는다.
  const leaveInputByKey = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Escape') {
      event.currentTarget.blur()
      return
    }
    if (onClose === undefined || event.key !== 'Enter') return
    // 한글을 조합하는 중의 Enter는 글자를 확정하는 것이다.
    // 누르고 있어서 반복되는 Enter는 방금 보낸 그 Enter다. 닫기로 치면 보내자마자 채팅창이 닫힌다.
    if (event.nativeEvent.isComposing || event.repeat) return
    if (draft.trim() !== '') return
    event.preventDefault()
    setDraft('')
    event.currentTarget.blur()
    onClose()
  }

  const isPresent = (userId: number) => people.some((person) => person.userId === userId)

  const placeholder = locked
    ? '잠시 뒤에 쓸 수 있습니다'
    : !connected
      ? '연결 중…'
      : MODES[mode].placeholder

  return (
    <section className={`${styles.panel} ${className ?? styles.defaultSize}`} aria-label="섬 채팅">
      <ol ref={listRef} className={styles.list} onScroll={onScroll} aria-live="polite">
        {islandId !== null && messages.isPending && (
          <li className={styles.info}>
            <HaruLoader label="채팅 기록을 불러오는 중" />
          </li>
        )}
        {messages.isError && <li className={styles.info}>채팅 기록을 불러오지 못했습니다</li>}
        {items?.length === 0 && whispers.length === 0 && (
          <li className={styles.info}>아직 메시지가 없습니다</li>
        )}
        {chatTimeline(items ?? [], whispers).map((entry) => {
          if (entry.kind === 'whisper') {
            const { whisper } = entry
            return (
              <WhisperLine
                key={`whisper-${whisper.key}`}
                whisper={whisper}
                present={isPresent(whisper.userId)}
                onWhisper={() => startWhisper(whisper.nickname)}
              />
            )
          }
          const { message } = entry
          return (
            <ChatLine
              key={message.id}
              message={message}
              mine={message.senderId === myUserId}
              present={isPresent(message.senderId)}
              onWhisper={() => startWhisper(message.senderName)}
              onReport={() =>
                setReportTarget({
                  type: 'CHAT_MESSAGE',
                  id: message.id,
                  label: `${message.senderName}: ${message.content}`,
                })
              }
            />
          )
        })}
      </ol>
      {notice !== null && (
        <p className={styles.notice} role="alert">
          {notice}
        </p>
      )}
      <form className={styles.form} onSubmit={send}>
        {mode === 'whisper' && (
          <WhisperRecipient
            people={people}
            name={recipientName}
            inputRef={recipientRef}
            onChange={changeRecipient}
            onDone={focusInput}
          />
        )}
        <div className={styles.formRow}>
          <button
            type="button"
            className={styles.modeButton}
            onClick={() => changeMode(MODES[mode].next)}
            aria-label={MODES[mode].hint}
          >
            {MODES[mode].label}
          </button>
          <input
            ref={inputRef}
            className={mode === 'whisper' ? `${styles.input} ${styles.whisperInput}` : styles.input}
            value={draft}
            onChange={(event) => changeDraft(event.target.value)}
            onKeyDown={leaveInputByKey}
            onFocus={() => setFocused(true)}
            onBlur={() => setFocused(false)}
            maxLength={MAX_LENGTH}
            placeholder={placeholder}
            aria-label={MODES[mode].inputLabel}
            autoComplete="off"
            disabled={locked}
          />
          <button
            type="submit"
            className={styles.sendButton}
            disabled={!connected || locked || draft.trim() === ''}
          >
            보내기
          </button>
        </div>
      </form>
      {reportTarget !== null && (
        <ReportDialog target={reportTarget} onClose={() => setReportTarget(null)} />
      )}
    </section>
  )
}

/** 메시지 한 줄. 남의 닉네임은 눌러 귓속말을 시작할 수 있고, 남이 쓴, 가려지지 않은 메시지에만 [신고]를 단다. */
function ChatLine({
  message,
  mine,
  present,
  onWhisper,
  onReport,
}: {
  message: ChatMessage
  mine: boolean
  present: boolean
  onWhisper: () => void
  onReport: () => void
}) {
  return (
    <li className={mine ? `${styles.line} ${styles.mine}` : styles.line}>
      <span className={styles.sender}>
        {mine ? (
          message.senderName
        ) : (
          <NicknameButton nickname={message.senderName} present={present} onWhisper={onWhisper} />
        )}
      </span>
      <span className={message.blinded ? styles.blinded : styles.content}>{message.content}</span>
      <time className={styles.time} dateTime={message.sentAt}>
        {TIME.format(new Date(message.sentAt))}
      </time>
      {!mine && !message.blinded && (
        <button
          type="button"
          className={styles.reportButton}
          onClick={onReport}
          aria-label={`${message.senderName}님의 메시지 신고`}
        >
          신고
        </button>
      )}
    </li>
  )
}

/** 주고받은 귓속말 한 줄. 저장되지 않아 신고할 수 없다 (사용자 신고의 설명에 적는다). 상대의 닉네임을 눌러 답할 수 있다. */
function WhisperLine({
  whisper,
  present,
  onWhisper,
}: {
  whisper: Whisper
  present: boolean
  onWhisper: () => void
}) {
  return (
    <li className={`${styles.line} ${styles.whisper}`}>
      <span className={styles.sender}>
        <NicknameButton nickname={whisper.nickname} present={present} onWhisper={onWhisper} />
        {whisper.direction === 'sent' ? '님에게' : '님이'}
      </span>
      <span className={styles.content}>{whisper.content}</span>
      <time className={styles.time} dateTime={whisper.sentAt}>
        {TIME.format(new Date(whisper.sentAt))}
      </time>
      {whisper.failed && <span className={styles.failed}>전달되지 않았어요</span>}
    </li>
  )
}
