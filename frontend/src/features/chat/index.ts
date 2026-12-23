/**
 * 채팅창, 말풍선, 신고, 경고 배너, 관리자 신고·채팅 관리 화면.
 *
 * 다른 기능은 이 파일이 내보낸 것만 쓴다 (import ... from '@/features/chat').
 * 이 폴더 안의 다른 파일을 밖에서 직접 가져오면 ESLint가 막는다.
 *
 * 3D 섬 화면에 붙이는 법:
 * - 채팅창: <ChatPanel islandId={지금 섬} className={크기} visible={펼쳤는지} />  ([전체]와 [근처]를 창 안에서 고른다. 메시지 신고도 창 안에 있다)
 *   키보드로도 여닫으려면 두 가지를 더 준다: focusRequest={Enter로 열 때마다 +1} onClose={접기}  (specs/chat.md "키보드로 여닫기")
 *   focusRequest가 바뀌면 입력칸에 초점을 주고, 빈 입력칸에서 Enter를 누르면 onClose를 부른다. 닫는 Enter는 window까지 올라가므로
 *   여는 쪽은 event.target으로 걸러야 한다 (입력칸에서 난 Enter면 열지 않기)
 * - 귓속말: ChatPanel에 people={지금 섬에 접속한 다른 사람들 [{ userId, nickname }]}을 주면 [귓속말]로 보낼 수 있다. 받는 것은 채팅창이
 *   한다. 접어 둔 동안 받으면 useUnreadWhisper(섬 번호)가 true가 된다 (채팅창 여는 버튼에 점을 띄우는 데 쓴다)
 * - 말풍선·쓰는 중 알림 받기: 섬 화면에서 useLocalChat(지금 섬) 을 한 번 부른다
 * - 말풍선 그리기: 아바타마다 const text = useBubble(userId) → null이 아닐 때만 <Html>{text}</Html>
 * - 쓰는 중 표시 그리기: 아바타마다 const typing = useTyping(userId) → true일 때 "• • •". 받는 것은 위의 useLocalChat이 같이 한다
 * - 사용자 신고: 열 때만 그린다
 *   {target !== null && <ReportDialog target={{ type: 'USER', id: 회원 id, label: 닉네임 }} onClose={닫기} />}
 * - 경고 배너: 로그인한 화면에 <WarningBanner onOpen={받은 경고 창 열기} /> 를 하나 둔다. [?]를 누르면 onOpen을 부른다. 경고가 없으면 아무것도 그리지 않는다. 위치는 붙이는 쪽이 잡는다
 * - 받은 경고 창: <MyWarningsDialog open={열었는지} onClose={닫기} />  (공지·문의 창과 같은 모양. 닫혀 있으면 아무것도 그리지 않는다)
 *
 * 관리자 화면에 붙이는 법 (features/admin/sections.tsx 의 element):
 * - [신고] 메뉴: <AdminReports />
 * - [채팅 관리] 메뉴: <AdminChatManagement />
 */
export { AdminChatManagement } from './AdminChatManagement'
export { AdminReports } from './AdminReports'
export { useBubble } from './bubbleStore'
export { ChatPanel } from './ChatPanel'
export { DevPage } from './DevPage'
export { MyWarningsDialog } from './MyWarningsDialog'
export { ReportDialog, type ReportTarget } from './ReportDialog'
export { useTyping } from './typingStore'
export { useUnreadWhisper } from './whisperStore'
export { useLocalChat } from './useLocalChat'
export { WarningBanner } from './WarningBanner'
