import { useEffect, useState } from 'react'
import { useMe, useRealtimeConnection, useSession } from '@/features/auth'
import { useIsland, useMyIslands } from '@/features/island'
import { publish, useStompStatus } from '@/shared/ws'
import { AdminChatManagement } from './AdminChatManagement'
import { AdminReports } from './AdminReports'
import { useBubble } from './bubbleStore'
import { ChatPanel } from './ChatPanel'
import { MyWarningsDialog } from './MyWarningsDialog'
import { ReportDialog, type ReportTarget } from './ReportDialog'
import { useTyping } from './typingStore'
import { useLocalChat } from './useLocalChat'
import { WarningBanner } from './WarningBanner'

/** 섬 입장이 처리된 뒤에 자리를 보내려고 두는 틈. 서버는 받은 순서를 지키지 않아, 입장보다 먼저 닿은 자리는 버려진다. */
const STAND_DELAY_MS = 500
/** Enter를 이미 쓰는 곳. 여기서 누른 Enter는 채팅창을 여는 데 쓰지 않는다 (글쓰기, 버튼 누르기, 떠 있는 창). */
const ENTER_USED_HERE = 'input, textarea, select, button, a, [contenteditable], [aria-modal="true"]'

/**
 * 개발 화면에서는 아바타가 없어 자리를 보내지 않는다. 서버는 자리를 모르는 사람을 "가까이 있는 사람"에서 뺀다
 * (WorldFacade.nearbyUsers). 그래서 섬 한가운데(0, 0)에 서 있다고 한 번 알린다. 같은 화면을 연 사람끼리는 모두 가까이 있게 된다.
 */
function standAtCenter(islandId: number): void {
  publish(`/app/island/${islandId}/move`, {
    seq: Date.now(),
    x: 0,
    z: 0,
    rotY: 0,
    animState: 'IDLE',
  })
}

/**
 * 개발용 화면 (http://localhost:5173/dev/chat). 3D 섬 없이 채팅창과 말풍선만 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 *
 * 먼저 /login 에서 로그인한 뒤 연다. 로그인돼 있으면 실시간 연결을 시작하고 초대받은 섬이 있으면 그 섬, 없으면 내 섬의 채팅을 띄운다.
 * 연결은 사용자당 하나라, 같은 계정으로 3D 섬 화면(/)을 다른 탭에 열어 두면 그 탭이 밀려난다.
 * 두 사람이 주고받는 것을 보려면 다른 브라우저(또는 시크릿 창)에 다른 계정으로 로그인해 같은 섬에서 연다.
 */
export function DevPage() {
  const signedIn = useSession((state) => state.status === 'authenticated')
  return (
    <main style={{ padding: 24 }}>
      <h1>채팅 개발 화면 (전체 채팅·근접 말풍선·귓속말·신고·경고)</h1>
      {signedIn ? (
        <SignedInChat />
      ) : (
        <p>로그인한 뒤에 열어 주세요 (/login). 확인 중이면 곧 바뀝니다.</p>
      )}
    </main>
  )
}

/**
 * 서버는 "지금 들어가 있는 섬"으로 보낸 채팅만 받는다 (specs/chat.md). 3D 화면이 하는 섬 입장(/app/island/{id}/enter)을
 * 여기서 대신 보낸다. 다시 연결되면 서버가 입장을 잊으므로 connectionId가 바뀔 때마다 다시 보낸다.
 * 입장 뒤에는 자리도 한 번 보낸다 (standAtCenter).
 *
 * 메시지 신고는 채팅창 안에 있다. 사용자 신고(섬 화면에서는 섬 관리 창에 있다)는 섬 멤버 줄의 버튼으로 열어 본다.
 *
 * 채팅창을 Enter로 여닫는 것도 섬 화면 대신 여기서 해 본다 (ChatPanel의 focusRequest · onClose).
 */
function SignedInChat() {
  useRealtimeConnection()
  const me = useMe().data
  const myUserId = me?.id ?? null
  // 3D 화면과 같은 섬을 고른다: 초대받은 섬(MEMBER)이 있으면 그 섬, 없으면 내 섬 (world/currentIsland).
  const islands = useMyIslands().data
  const islandId =
    (islands?.find((island) => island.role === 'MEMBER') ?? islands?.[0])?.islandId ?? null
  useLocalChat(islandId)
  const members = useIsland(islandId).data?.members ?? []
  const status = useStompStatus((state) => state.status)
  const connectionId = useStompStatus((state) =>
    state.status === 'connected' ? state.connectionId : 0,
  )
  const [reportTarget, setReportTarget] = useState<ReportTarget | null>(null)
  const [warningsOpen, setWarningsOpen] = useState(false)
  const [chatOpen, setChatOpen] = useState(true)
  const [focusRequest, setFocusRequest] = useState(0)

  useEffect(() => {
    if (islandId === null || connectionId === 0) return
    publish(`/app/island/${islandId}/enter`, {})
    const timer = window.setTimeout(() => standAtCenter(islandId), STAND_DELAY_MS)
    return () => window.clearTimeout(timer)
  }, [islandId, connectionId])

  // 글을 쓰는 중이 아닐 때 Enter를 누르면 채팅창을 펴고 입력칸에 초점을 준다.
  // 빈 칸의 Enter로 접을 때 그 Enter가 여기까지 올라온다. 그때는 초점이 이미 빠져 있어서, 지금 초점이 있는 곳이 아니라
  // 키를 누른 곳(event.target)을 봐야 접자마자 다시 펴지지 않는다.
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Enter' || event.repeat || event.isComposing) return
      if (event.target instanceof Element && event.target.closest(ENTER_USED_HERE) !== null) return
      event.preventDefault()
      setChatOpen(true)
      setFocusRequest((request) => request + 1)
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [])

  return (
    <>
      <WarningBanner onOpen={() => setWarningsOpen(true)} />
      <p>
        <button type="button" onClick={() => setWarningsOpen(true)}>
          받은 경고 보기
        </button>{' '}
        확인한 경고도 여기서 다시 볼 수 있다 (섬 화면에서는 [메뉴]의 [받은 경고]).
      </p>
      <p>
        섬 번호: {islandId ?? '받는 중'} · 연결: {status}
      </p>
      <h2>머리 위 말풍선 (3D 아바타 대신)</h2>
      <ul>
        {members.map((member) => (
          <BubbleRow
            key={member.userId}
            userId={member.userId}
            nickname={member.userId === myUserId ? `${member.nickname} (나)` : member.nickname}
            onReport={
              member.userId === myUserId
                ? null
                : () => setReportTarget({ type: 'USER', id: member.userId, label: member.nickname })
            }
          />
        ))}
      </ul>
      <p>
        <button type="button" onClick={() => islandId !== null && standAtCenter(islandId)}>
          자리 다시 보내기 (0, 0)
        </button>{' '}
        채팅창에서 [전체]를 눌러 [근처]로 바꾸고 보내면 위에 4초 동안 뜬다. 입력칸에 글을 쓰는
        동안에는 "• • •"가 뜬다 (나와, 같은 화면을 연 가까운 사람에게). 한 번 더 눌러 [귓속말]로
        바꾸면 섬 멤버 한 명에게만 보낸다. 접속하지 않은 멤버에게 보내면 "전달되지 않았어요"가
        붙는다.
      </p>
      <p>
        <button
          type="button"
          onClick={() => setChatOpen((open) => !open)}
          aria-expanded={chatOpen}
          aria-controls="dev-chat"
        >
          채팅창 {chatOpen ? '접기' : '펴기'}
        </button>{' '}
        화면의 빈 곳을 누른 뒤 Enter를 누르면 펴지고 입력칸에 초점이 간다. 빈 입력칸에서 Enter를
        누르면 접힌다. 버튼으로 펴면 초점은 주지 않는다. 입력칸에서 Esc를 누르면 초점만 빠지고 쓰던
        글은 남는다.
      </p>
      <div id="dev-chat" hidden={!chatOpen}>
        <ChatPanel
          islandId={islandId}
          // 개발 화면은 누가 접속했는지 모르므로 섬 멤버 모두를 넘긴다. 없는 사람에게 보내면 서버가 거부하는 것도 볼 수 있다.
          people={members.filter((member) => member.userId !== myUserId)}
          visible={chatOpen}
          focusRequest={focusRequest}
          onClose={() => setChatOpen(false)}
        />
      </div>
      {me?.role === 'ADMIN' && (
        <>
          <h2>관리자 화면 (관리자 계정에만 보인다)</h2>
          <AdminReports />
          <AdminChatManagement />
        </>
      )}
      <MyWarningsDialog open={warningsOpen} onClose={() => setWarningsOpen(false)} />
      {reportTarget !== null && (
        <ReportDialog target={reportTarget} onClose={() => setReportTarget(null)} />
      )}
    </>
  )
}

/**
 * 3D에서는 아바타가 이렇게 쓴다: 글이 있을 때만 말풍선을 그리고, 말풍선이 없고 쓰는 중이면 "• • •"를 그린다 (진짜 말풍선이 먼저).
 * 나 자신은 신고할 수 없어 버튼이 없다.
 */
function BubbleRow({
  userId,
  nickname,
  onReport,
}: {
  userId: number
  nickname: string
  onReport: (() => void) | null
}) {
  const text = useBubble(userId)
  const typing = useTyping(userId)
  return (
    <li>
      {nickname}:{' '}
      {text === null ? (
        typing ? (
          <strong>• • • (쓰는 중)</strong>
        ) : (
          <span style={{ color: '#7b8794' }}>(말풍선 없음)</span>
        )
      ) : (
        <strong>{text}</strong>
      )}{' '}
      {onReport !== null && (
        <button type="button" onClick={onReport}>
          사용자 신고
        </button>
      )}
    </li>
  )
}
