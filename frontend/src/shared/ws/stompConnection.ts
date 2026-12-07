import { Client, type IFrame, type StompSubscription } from '@stomp/stompjs'
import {
  nextActionFor,
  reasonFromCloseCode,
  reasonFromErrorMessage,
  type StopReason,
  type WsReason,
} from './closeReason'
import { setStompNotice, setStompStatus, setStompStopped } from './stompStatus'

/** 로그인 기능이 주는 Access Token. expiresAt은 로그인 응답의 accessTokenExpiresAt (UTC ISO-8601). */
export type AccessToken = { token: string; expiresAt: string }

/**
 * 토큰을 꺼내고 재발급하는 방법. 토큰 보관과 재발급은 로그인 기능의 일이라 바깥에서 넣어 준다.
 * refresh는 재발급이 401이면 null을 돌려준다 (로그인 화면으로 가야 함). 네트워크 오류면 예외를 던진다.
 * refresh는 REST와 같은 재발급 함수여야 한다: 진행 중인 재발급이 있으면 새로 보내지 않고 그 결과를 같이 기다린다.
 * Refresh Token은 쓸 때마다 바뀌어서, STOMP와 REST가 따로 거의 동시에 재발급하면 두 번째가 REFRESH_TOKEN_REUSED로 로그아웃된다.
 */
export type StompAuth = {
  getToken: () => AccessToken | null
  refresh: () => Promise<AccessToken | null>
}

export type MessageHandler = (body: unknown) => void

/** 서버(WebSocketConfig)와 같은 값. 10초마다 신호를 주고받아 죽은 연결을 알아챈다. */
const HEARTBEAT_MS = 10_000
/** 만료 90초 전에 새 토큰으로 새 연결을 맺는다 (specs/world.md: 1~2분 전). */
const ROTATE_BEFORE_EXPIRY_MS = 90_000
const RETRY_BASE_MS = 1_000
const RETRY_MAX_MS = 30_000

/** WebSocket 연결 하나. 재연결할 때마다 새로 만들고, "교체 예정" 표시도 연결마다 따로 둔다. */
type Connection = {
  client: Client
  token: AccessToken
  /** 선제 재연결로 교체되는 연결. 이 연결이 받은 REPLACED는 내가 교체한 것이라 무시한다. */
  replacing: boolean
  /** WebSocket이 열렸는지. 열리지도 못했으면 네트워크 문제로 본다. */
  socketOpened: boolean
  /** CONNECT가 받아들여졌는지. */
  connected: boolean
  /** ERROR 프레임과 close 이벤트 중 먼저 받은 사유. */
  reason: WsReason | undefined
  /** 끊김을 이미 처리했는지. ERROR 프레임 뒤에 close 이벤트가 또 오므로 한 번만 처리한다. */
  closed: boolean
  /** 이 연결에서 구독한 것 (구독 번호 → 구독). */
  subscriptions: Map<number, StompSubscription>
}

function wsUrl(): string {
  const protocol = window.location.protocol === 'https:' ? 'wss' : 'ws'
  return `${protocol}://${window.location.host}/ws`
}

function parseBody(body: string): unknown {
  if (body === '') return undefined
  try {
    return JSON.parse(body)
  } catch {
    return body
  }
}

/**
 * 사용자당 하나뿐인 STOMP 연결을 관리한다 (specs/world.md의 WebSocket 연결 인증과 세션 규칙).
 *
 * - 끊기면 사유를 보고 재발급 후 재연결, 잠시 뒤 재연결, 또는 멈춤을 고른다 (closeReason.ts).
 * - 만료 전에 새 연결을 먼저 맺고 옛 연결을 닫는다. 다른 사람 화면에 퇴장·입장이 깜빡이지 않게 하기 위해서다.
 * - 구독을 기억했다가 연결이 바뀌면 새 연결에 다시 구독한다. 쓰는 쪽은 재연결을 신경 쓰지 않아도 된다.
 */
export class StompConnectionManager {
  private auth: StompAuth | null = null
  private current: Connection | null = null
  /** 선제 재연결로 맺는 중인 새 연결. 성공하면 current가 된다. */
  private candidate: Connection | null = null
  private retryCount = 0
  /** CONNECT가 사유 없이 거부돼 재발급을 한 번 해 봤는지. */
  private silentRejectRetried = false
  /** 방금 재발급한 토큰으로 연결하는 중인지. 이 연결도 TOKEN_EXPIRED면 재발급을 반복하지 않고 멈춘다 (errors.md: 재발급 후 재시도는 한 번만). */
  private afterRefresh = false
  private retryTimer: ReturnType<typeof setTimeout> | undefined
  private rotateTimer: ReturnType<typeof setTimeout> | undefined
  private nextSubscriptionId = 1
  private readonly subscriptions = new Map<
    number,
    { destination: string; handler: MessageHandler }
  >()

  /** 로그인한 뒤 한 번 부른다. 이미 시작했으면 아무것도 하지 않는다. */
  start(auth: StompAuth): void {
    if (this.auth) return
    this.auth = auth
    this.retryCount = 0
    this.silentRejectRetried = false
    this.afterRefresh = false
    setStompStatus('connecting')
    this.open(auth.getToken())
  }

  /** 로그아웃할 때 부른다. 다시 연결하지 않는다. 구독 목록은 남겨 두어 다시 start하면 이어서 받는다. */
  stop(): void {
    this.auth = null
    this.clearTimers()
    this.discard(this.candidate)
    this.discard(this.current)
    this.candidate = null
    this.current = null
    setStompStatus('idle')
  }

  /** 구독한다. 연결이 바뀌어도 유지되고, 돌려받은 함수를 부르면 끊는다. */
  subscribe(destination: string, handler: MessageHandler): () => void {
    const id = this.nextSubscriptionId++
    this.subscriptions.set(id, { destination, handler })
    if (this.current?.connected) this.subscribeOn(this.current, id)
    return () => {
      this.subscriptions.delete(id)
      for (const connection of [this.current, this.candidate]) {
        connection?.subscriptions.get(id)?.unsubscribe()
        connection?.subscriptions.delete(id)
      }
    }
  }

  /** 보낸다. 연결되어 있지 않으면 보내지 않고 false를 돌려준다 (좌표처럼 곧 다시 보낼 값은 버려도 된다). */
  publish(destination: string, body: unknown): boolean {
    const connection = this.current
    if (!connection?.connected) return false
    connection.client.publish({ destination, body: JSON.stringify(body) })
    return true
  }

  private open(token: AccessToken | null): void {
    if (!this.auth) return
    if (!token) {
      this.stopWith('LOGIN_REQUIRED')
      return
    }
    this.current = this.connect(token)
  }

  private connect(token: AccessToken): Connection {
    const connection: Connection = {
      client: new Client(),
      token,
      replacing: false,
      socketOpened: false,
      connected: false,
      reason: undefined,
      closed: false,
      subscriptions: new Map(),
    }
    const client = connection.client
    client.webSocketFactory = () => {
      const socket = new WebSocket(wsUrl())
      socket.addEventListener('open', () => {
        connection.socketOpened = true
      })
      return socket
    }
    client.connectHeaders = { Authorization: `Bearer ${token.token}` }
    client.heartbeatIncoming = HEARTBEAT_MS
    client.heartbeatOutgoing = HEARTBEAT_MS
    // 라이브러리의 자동 재연결은 끈다. 사유를 보고 직접 정한다.
    client.reconnectDelay = 0
    client.onConnect = () => this.handleConnected(connection)
    client.onStompError = (frame: IFrame) => {
      connection.reason ??= reasonFromErrorMessage(frame.headers['message'])
      // ERROR 프레임을 받으면 서버가 닫기를 기다리지 않고 스스로 정리한다.
      this.handleClosed(connection)
    }
    client.onWebSocketClose = (event: CloseEvent) => {
      connection.reason ??= reasonFromCloseCode(event.code)
      this.handleClosed(connection)
    }
    client.activate()
    return connection
  }

  private handleConnected(connection: Connection): void {
    connection.connected = true
    if (connection === this.candidate) {
      // 선제 재연결 성공: 새 연결로 바꾸고 옛 연결을 닫는다. 서버가 옛 연결을 REPLACED로 먼저 닫았으면 current는 이미 비어 있다.
      const old = this.current
      this.candidate = null
      this.current = connection
      this.discard(old)
    } else if (connection !== this.current) {
      this.discard(connection)
      return
    }
    this.retryCount = 0
    this.silentRejectRetried = false
    this.afterRefresh = false
    for (const id of this.subscriptions.keys()) this.subscribeOn(connection, id)
    setStompStatus('connected')
    this.scheduleRotation(connection.token)
  }

  private handleClosed(connection: Connection): void {
    if (connection.closed) return
    connection.closed = true
    void connection.client.deactivate()

    if (!this.auth) return

    if (connection === this.candidate) {
      this.candidate = null
      if (this.current) {
        // 선제 재연결 실패: 지금 연결을 그대로 쓴다. 만료되면 TOKEN_EXPIRED로 재발급한다.
        this.current.replacing = false
        return
      }
      // 옛 연결은 이미 닫혔고 새 연결도 실패함: 이 연결의 끊김으로 처리한다.
    } else if (connection === this.current) {
      this.current = null
      if (connection.replacing && this.candidate) {
        // 교체 중인 옛 연결이 닫힘 (서버가 새 CONNECT를 받고 REPLACED로 닫은 경우 포함): 새 연결이 이어받는다.
        return
      }
    } else {
      // 이미 교체되어 버린 연결.
      return
    }

    this.clearTimers()
    this.discard(this.candidate)
    this.candidate = null

    const afterRefresh = this.afterRefresh
    this.afterRefresh = false
    const reason = connection.reason
    if (reason === 'TOKEN_EXPIRED' && afterRefresh) {
      // 재발급한 토큰도 만료라고 함: 서버 설정 문제일 수 있어 재발급 API를 연달아 부르지 않는다.
      this.stopWith('LOGIN_REQUIRED')
      return
    }
    if (reason) {
      const action = nextActionFor(reason)
      if (action.type === 'STOP') this.stopWith(action.stopReason)
      else if (action.type === 'REFRESH_AND_RECONNECT') void this.refreshAndReconnect()
      else {
        // 섬에서 내보내짐(4006): 그 섬 채널 구독을 버리고 다시 연결한다. 남겨 두면 새 연결이 그 채널을 다시 구독하다가
        // NOT_ISLAND_MEMBER로 닫혀 연결 전체가 멈춘다. 같은 사유가 되풀이돼도 몰아서 다시 붙지 않게 retryLater로 기다렸다가 연다.
        this.dropIslandSubscriptions()
        setStompNotice(action.notice)
        this.retryLater()
      }
      return
    }

    if (connection.socketOpened && !connection.connected) {
      // CONNECT 직후 사유 없이 끊김: ERROR 프레임이 닿기 전에 닫혔을 수 있다. 재발급을 한 번 해 보고 다시 연결한다.
      if (this.silentRejectRetried) {
        this.stopWith('CONNECT_FAILED')
        return
      }
      this.silentRejectRetried = true
      void this.refreshAndReconnect()
      return
    }
    // 네트워크 문제(1006 등): 잠시 뒤 다시 연결한다.
    this.retryLater()
  }

  private async refreshAndReconnect(): Promise<void> {
    const auth = this.auth
    if (!auth) return
    setStompStatus('reconnecting')
    let token: AccessToken | null
    try {
      token = await auth.refresh()
    } catch {
      // 재발급을 기다리는 사이에 stop()됐으면(로그아웃) 다시 연결하지 않는다. 아래 성공 경로와 같은 확인이다.
      if (this.auth !== auth) return
      // 재발급 요청 자체가 실패함 (네트워크): 잠시 뒤 지금 토큰으로 다시 해 본다. 만료면 TOKEN_EXPIRED로 다시 온다.
      this.retryLater()
      return
    }
    if (this.auth !== auth) return
    if (!token) {
      this.stopWith('LOGIN_REQUIRED')
      return
    }
    this.afterRefresh = true
    this.open(token)
  }

  /**
   * 잠시 뒤 지금 토큰으로 다시 연결한다. 토큰은 열 때 다시 읽는다. 그사이 토큰이 지워졌으면(로그아웃 등) 옛 토큰으로 붙지 않고
   * open이 LOGIN_REQUIRED로 멈춘다.
   */
  private retryLater(): void {
    setStompStatus('reconnecting')
    const delay = Math.min(RETRY_BASE_MS * 2 ** this.retryCount, RETRY_MAX_MS)
    this.retryCount++
    this.retryTimer = setTimeout(() => this.open(this.auth?.getToken() ?? null), delay)
  }

  /** 섬 채널(/topic/island/...) 구독을 모두 버린다. 화면이 나중에 해제 함수를 불러도 이미 없으니 아무 일도 없다. */
  private dropIslandSubscriptions(): void {
    for (const [id, subscription] of this.subscriptions) {
      if (subscription.destination.startsWith('/topic/island/')) this.subscriptions.delete(id)
    }
  }

  private scheduleRotation(token: AccessToken): void {
    clearTimeout(this.rotateTimer)
    const delay = Date.parse(token.expiresAt) - ROTATE_BEFORE_EXPIRY_MS - Date.now()
    // 이미 지났으면 하지 않는다. 만료되면 서버가 TOKEN_EXPIRED로 끊어서 재발급한다.
    if (Number.isNaN(delay) || delay <= 0) return
    this.rotateTimer = setTimeout(() => void this.rotate(), delay)
  }

  /** 만료 전에 새 토큰으로 새 연결을 먼저 맺는다. 성공하면 handleConnected가 옛 연결을 닫는다. */
  private async rotate(): Promise<void> {
    const auth = this.auth
    const current = this.current
    if (!auth || !current || this.candidate) return
    let token: AccessToken | null
    try {
      token = await auth.refresh()
    } catch {
      return
    }
    if (!token || this.auth !== auth || this.current !== current) return
    // 새 CONNECT 전에 표시한다. 서버는 새 연결을 받는 순간 옛 연결을 REPLACED로 닫는데, 그게 새 연결의 CONNECTED보다 먼저 올 수 있다.
    current.replacing = true
    this.candidate = this.connect(token)
  }

  private subscribeOn(connection: Connection, id: number): void {
    const entry = this.subscriptions.get(id)
    if (!entry || connection.subscriptions.has(id)) return
    const subscription = connection.client.subscribe(entry.destination, (message) =>
      entry.handler(parseBody(message.body)),
    )
    connection.subscriptions.set(id, subscription)
  }

  private stopWith(reason: StopReason): void {
    this.auth = null
    this.clearTimers()
    this.discard(this.candidate)
    this.discard(this.current)
    this.candidate = null
    this.current = null
    setStompStopped(reason)
  }

  /** 연결을 닫는다. 이미 처리 중인 연결로 표시해 두어 닫힘 이벤트가 다시 처리되지 않게 한다. */
  private discard(connection: Connection | null): void {
    if (!connection || connection.closed) return
    connection.closed = true
    void connection.client.deactivate()
  }

  private clearTimers(): void {
    clearTimeout(this.retryTimer)
    clearTimeout(this.rotateTimer)
    this.retryTimer = undefined
    this.rotateTimer = undefined
  }
}
