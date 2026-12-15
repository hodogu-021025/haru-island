/**
 * 채팅창, 말풍선.
 *
 * 다른 기능은 이 파일이 내보낸 것만 쓴다 (import ... from '@/features/chat').
 * 이 폴더 안의 다른 파일을 밖에서 직접 가져오면 ESLint가 막는다.
 *
 * 3D 섬 화면에 붙이는 법:
 * - 채팅창: <ChatPanel islandId={지금 섬} className={크기} visible={펼쳤는지} />  ([전체]와 [근처]를 창 안에서 고른다)
 * - 말풍선 받기: 섬 화면에서 useLocalChat(지금 섬) 을 한 번 부른다
 * - 말풍선 그리기: 아바타마다 const text = useBubble(userId) → null이 아닐 때만 <Html>{text}</Html>
 */
export { useBubble } from './bubbleStore'
export { ChatPanel } from './ChatPanel'
export { DevPage } from './DevPage'
export { sendLocalChat, useLocalChat } from './useLocalChat'
