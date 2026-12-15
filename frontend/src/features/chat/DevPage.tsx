import { useEffect } from 'react'
import { useRealtimeConnection, useSession } from '@/features/auth'
import { useMyIslands } from '@/features/island'
import { publish, useStompStatus } from '@/shared/ws'
import { ChatPanel } from './ChatPanel'

/**
 * 개발용 화면 (http://localhost:5173/dev/chat). 3D에 붙기 전까지 이 기능의 화면을 여기서 띄워 보며 개발한다.
 * 개발 서버에서만 열리고 배포 빌드에는 주소가 없다.
 *
 * 먼저 /login 에서 로그인한 뒤 연다. 로그인돼 있으면 실시간 연결을 시작하고 내 섬 목록의 첫 섬 채팅을 띄운다.
 * 연결은 사용자당 하나라, 같은 계정으로 3D 섬 화면(/)을 다른 탭에 열어 두면 그 탭이 밀려난다.
 * 두 사람이 주고받는 것을 보려면 다른 브라우저(또는 시크릿 창)에 다른 계정으로 로그인해 같은 섬에서 연다.
 */
export function DevPage() {
  const signedIn = useSession((state) => state.status === 'authenticated')
  return (
    <main style={{ padding: 24 }}>
      <h1>채팅 개발 화면 (전체 채팅)</h1>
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
 */
function SignedInChat() {
  useRealtimeConnection()
  const islandId = useMyIslands().data?.[0]?.islandId ?? null
  const status = useStompStatus((state) => state.status)
  const connectionId = useStompStatus((state) =>
    state.status === 'connected' ? state.connectionId : 0,
  )

  useEffect(() => {
    if (islandId !== null && connectionId !== 0) publish(`/app/island/${islandId}/enter`, {})
  }, [islandId, connectionId])

  return (
    <>
      <p>
        섬 번호: {islandId ?? '받는 중'} · 연결: {status}
      </p>
      <ChatPanel islandId={islandId} />
    </>
  )
}
