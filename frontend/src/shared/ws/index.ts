import { StompConnectionManager, type MessageHandler, type StompAuth } from './stompConnection'

/**
 * 실시간 연결(STOMP). 채팅·알림·좌표 동기화가 같이 쓴다. 사용자당 연결은 하나라서 앱 전체가 이 연결 하나를 나눠 쓴다.
 *
 * - 로그인 기능이 로그인 뒤 startStomp(토큰 꺼내기·재발급 방법)를 부르고, 로그아웃 때 stopStomp()를 부른다.
 * - 기능은 subscribe / publish만 쓴다. 재연결되어도 구독은 이어진다.
 * - 연결이 멈춘 이유(로그인 필요, 다른 탭 등)는 useStompStatus로 읽고, 화면 이동·안내는 앱이 정한다.
 * - 섬 접근이 없어져(notice ISLAND_ACCESS_REVOKED, 빠진 섬은 noticeIslandId) 다시 연결할 때는 그 섬 채널(/topic/island/{id}/...) 구독을
 *   다시 걸지 않는다. 다른 섬의 구독은 이어진다. 지금 보던 섬이면 화면이 내 섬으로 이동해 새로 구독한다.
 * - 로그아웃(stopStomp)하면 기억한 구독을 모두 비운다.
 *
 * 예: const off = subscribe('/topic/island/3/presence', (body) => { ... }); 화면이 사라질 때 off()
 */

const manager = new StompConnectionManager()

export function startStomp(auth: StompAuth): void {
  manager.start(auth)
}

export function stopStomp(): void {
  manager.stop()
}

/**
 * 구독한다. 돌려받은 함수를 부르면 구독을 끊는다. body는 서버가 보낸 JSON이며, 모양은 각 기능이 확인해서 쓴다.
 * 재연결 사이(옛 연결이 닫히고 새 연결의 구독이 다시 걸리기 전)에 온 메시지는 받지 못한다.
 * 빠지면 안 되는 메시지(채팅 등)는 useStompStatus의 connectionId가 바뀔 때 기록 API로 빈 곳을 채운다.
 * (만료 전 연결 교체 때는 status가 connected 그대로라 connectionId로 알아야 한다. 섬 접속자·좌표는 그때 섬 입장을 다시 보낸다.)
 */
export function subscribe(destination: string, handler: MessageHandler): () => void {
  return manager.subscribe(destination, handler)
}

/** 보낸다. 연결이 없으면 보내지 않고 false. */
export function publish(destination: string, body: unknown): boolean {
  return manager.publish(destination, body)
}

export { clearStompNotice, useStompStatus } from './stompStatus'
export type { StompState, StompStatus } from './stompStatus'
export type { StompNotice, StopReason } from './closeReason'
export type { AccessToken, MessageHandler, StompAuth } from './stompConnection'
