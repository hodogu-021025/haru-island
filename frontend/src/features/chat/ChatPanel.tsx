import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useMe } from '@/features/auth'
import { publish, subscribe, useStompStatus } from '@/shared/ws'
import type { ChatMessage } from './api'
import { useChatMessages } from './queries'
import { ReportDialog, type ReportTarget } from './ReportDialog'
import { useChatLive } from './useChatLive'
import { sendLocalChat } from './useLocalChat'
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
/** 맨 아래에서 이만큼 안쪽이면 맨 아래를 보고 있는 것으로 친다. */
const STICK_DISTANCE_PX = 40
const SEND_FAILED = '보내지 못했습니다'
const TOO_FAST = '너무 빨리 보내고 있습니다. 10초 뒤에 다시 쓸 수 있습니다'
const TIME = new Intl.DateTimeFormat('ko-KR', { timeStyle: 'short' })

/** 누구에게 보낼지. all은 섬 전체(저장됨), local은 가까이 있는 사람에게만 말풍선으로(저장 안 됨). */
type SendMode = 'all' | 'local'

/** `/user/queue/errors`의 에러 코드. 모양이 다르면 null. */
function parseErrorCode(body: unknown): string | null {
  if (typeof body !== 'object' || body === null) return null
  const code = (body as Record<string, unknown>).code
  return typeof code === 'string' ? code : null
}

/**
 * 섬의 전체 채팅창 (specs/chat.md). 3D 섬 화면에 붙인다: <ChatPanel islandId={지금 섬} />
 *
 * - 기록(최근 50개)을 불러오고, 그 뒤로는 실시간으로 받는다 (useChatLive). 둘 다 같은 캐시라 화면은 구분하지 않는다.
 * - 내가 보낸 메시지도 서버가 섬 채널로 돌려준 것을 그린다. 보내자마자 미리 그리지 않는다 (금칙어가 ***로 바뀌어 온다).
 * - 입력칸 왼쪽 버튼으로 [전체]와 [근처]를 오간다. [근처]는 가까이 있는 사람에게만 말풍선으로 보낸다 (sendLocalChat).
 *   저장하지 않는 메시지라 목록에는 남지 않고, 아바타 머리 위에만 뜬다 (useBubble).
 * - 다른 사람의 메시지에는 [신고]가 붙는다 (ReportDialog). 내 메시지와 관리자가 가린 메시지에는 없다.
 *   자기 자신은 신고할 수 없고(서버가 거부), 가린 메시지는 이미 처리된 것이다.
 * - 보내지 못하면 "보내지 못했습니다"만 알리고 화면은 그대로 둔다 (specs/errors.md). 연결이 없을 때와 서버가 거부했을 때 모두.
 *   안내는 다시 쓰기 시작하면 지운다.
 * - 너무 빨리 보내서 거부되면(TOO_MANY_REQUESTS) 10초 동안 입력을 잠갔다가 풀고, 안내도 그때 지운다.
 *   전체 채팅과 근접 말풍선은 서버에서 같은 한도를 나눠 쓴다.
 * - 맨 아래를 보고 있을 때만 새 메시지를 따라 내려간다. 위로 올려 읽는 중이면 그대로 둔다.
 * - 입력칸에 쓰는 동안 아바타는 움직이지 않는다 (world의 isTyping이 입력칸의 키를 거른다).
 *
 * @param islandId 지금 들어가 있는 섬. null이면 섬 번호를 받는 중이라 아무것도 부르지 않는다
 */
export function ChatPanel({ islandId }: { islandId: number | null }) {
  const myUserId = useMe().data?.id ?? null
  const messages = useChatMessages(islandId)
  useChatLive(islandId)
  const started = useStompStatus((state) => state.status !== 'idle')
  const connected = useStompStatus((state) => state.status === 'connected')
  const [draft, setDraft] = useState('')
  const [mode, setMode] = useState<SendMode>('all')
  const [notice, setNotice] = useState<string | null>(null)
  const [locked, setLocked] = useState(false)
  const [reportTarget, setReportTarget] = useState<ReportTarget | null>(null)
  const lastSentAtRef = useRef(0)
  const listRef = useRef<HTMLOListElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const stickRef = useRef(true)
  const unlockTimerRef = useRef<number | null>(null)
  const wasLockedRef = useRef(false)

  const items = messages.data
  const lastId = items?.[items.length - 1]?.id

  useEffect(() => {
    const list = listRef.current
    if (list && stickRef.current) list.scrollTop = list.scrollHeight
  }, [lastId])

  // 잠겼던 입력칸은 초점을 잃는다. 풀리면 바로 이어 쓸 수 있게 초점을 돌려준다.
  useEffect(() => {
    if (!locked && wasLockedRef.current) inputRef.current?.focus()
    wasLockedRef.current = locked
  }, [locked])

  // 화면이 사라지면 잠금 풀기 예약도 지운다.
  useEffect(
    () => () => {
      if (unlockTimerRef.current !== null) window.clearTimeout(unlockTimerRef.current)
    },
    [],
  )

  // 서버는 보내기를 거부해도 연결을 끊지 않고 에러 큐로 알린다 (specs/chat.md).
  useEffect(() => {
    if (!started) return
    return subscribe(ERROR_QUEUE, (body) => {
      const code = parseErrorCode(body)
      if (code === null || Date.now() - lastSentAtRef.current > REJECT_WINDOW_MS) return
      if (code !== 'TOO_MANY_REQUESTS') {
        setNotice(SEND_FAILED)
        return
      }
      // 연달아 거부되면(한꺼번에 여러 개를 보냈을 때) 마지막 거부부터 다시 센다.
      setNotice(TOO_FAST)
      setLocked(true)
      if (unlockTimerRef.current !== null) window.clearTimeout(unlockTimerRef.current)
      unlockTimerRef.current = window.setTimeout(() => {
        unlockTimerRef.current = null
        setLocked(false)
        setNotice(null)
      }, COOLDOWN_MS)
    })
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

  const send = (event: FormEvent) => {
    event.preventDefault()
    const content = draft.trim()
    if (content === '' || islandId === null || myUserId === null || locked) return
    const sent =
      mode === 'local'
        ? sendLocalChat(islandId, myUserId, content)
        : publish(`/app/island/${islandId}/chat`, { content })
    if (!sent) {
      setNotice(SEND_FAILED)
      return
    }
    lastSentAtRef.current = Date.now()
    stickRef.current = true
    setNotice(null)
    setDraft('')
  }

  const placeholder = locked
    ? '잠시 뒤에 쓸 수 있습니다'
    : !connected
      ? '연결 중…'
      : mode === 'local'
        ? '가까이 있는 사람에게'
        : '메시지 입력'

  return (
    <section className={styles.panel} aria-label="섬 채팅">
      <ol ref={listRef} className={styles.list} onScroll={onScroll} aria-live="polite">
        {islandId !== null && messages.isPending && <li className={styles.info}>불러오는 중…</li>}
        {messages.isError && <li className={styles.info}>채팅 기록을 불러오지 못했습니다</li>}
        {items?.length === 0 && <li className={styles.info}>아직 메시지가 없습니다</li>}
        {items?.map((message) => (
          <ChatLine
            key={message.id}
            message={message}
            mine={message.senderId === myUserId}
            onReport={() =>
              setReportTarget({
                type: 'CHAT_MESSAGE',
                id: message.id,
                label: `${message.senderName}: ${message.content}`,
              })
            }
          />
        ))}
      </ol>
      {notice !== null && (
        <p className={styles.notice} role="alert">
          {notice}
        </p>
      )}
      <form className={styles.form} onSubmit={send}>
        <button
          type="button"
          className={styles.modeButton}
          onClick={() => setMode(mode === 'all' ? 'local' : 'all')}
          aria-label={
            mode === 'all'
              ? '지금 전체에게 보냄. 누르면 가까이 있는 사람에게만'
              : '지금 가까이 있는 사람에게만 보냄. 누르면 전체에게'
          }
        >
          {mode === 'all' ? '전체' : '근처'}
        </button>
        <input
          ref={inputRef}
          className={styles.input}
          value={draft}
          onChange={(event) => changeDraft(event.target.value)}
          maxLength={MAX_LENGTH}
          placeholder={placeholder}
          aria-label={mode === 'all' ? '채팅 메시지' : '근접 말풍선'}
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
      </form>
      {reportTarget !== null && (
        <ReportDialog target={reportTarget} onClose={() => setReportTarget(null)} />
      )}
    </section>
  )
}

/** 메시지 한 줄. 남이 쓴, 가려지지 않은 메시지에만 [신고]를 단다. */
function ChatLine({
  message,
  mine,
  onReport,
}: {
  message: ChatMessage
  mine: boolean
  onReport: () => void
}) {
  return (
    <li className={mine ? `${styles.line} ${styles.mine}` : styles.line}>
      <span className={styles.sender}>{message.senderName}</span>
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
