import { Client, type IFrame, type StompSubscription } from '@stomp/stompjs'
import {
  closeTargetOf,
  nextActionFor,
  reasonFromCloseCode,
  reasonFromErrorMessage,
  type StopReason,
  type WsReason,
} from './closeReason'
import {
  setStompConnected,
  setStompNotice,
  setStompStatus,
  setStompStopped,
  useStompStatus,
} from './stompStatus'

/**
 * 로그인 기능이 주는 Access Token. expiresAt은 로그인 응답의 accessTokenExpiresAt (UTC ISO-8601, 서버 시계).
 * localExpiresAt은 같은 만료를 이 브라우저 시계로 옮긴 값(ms)이다. PC 시계가 서버와 달라도 교체 시각이 어긋나지 않게 이것을 먼저 쓴다.
 */
export type AccessToken = { token: string; expiresAt: string; localExpiresAt?: number }

/** 이 브라우저 시계 기준의 만료 시각(ms). 옮긴 값이 없으면 서버 값을 그대로 읽는다. */
function expiryOf(token: AccessToken): number {
  return token.localExpiresAt ?? Date.parse(token.expiresAt)
}

/** 로그인 기능이 이미 더 늦게 끝나는 토큰을 받아 두었으면 그것. 없으면 null (그때만 재발급한다). */
function newerToken(auth: StompAuth, than: AccessToken): AccessToken | null {
  const latest = auth.getToken()
  return latest && latest.token !== than.token && expiryOf(latest) > expiryOf(than) ? latest : null
}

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
/**
 * 이만큼 유지된 연결만 "정상"으로 보고 재연결 간격을 처음으로 돌린다.
 * 연결되자마자 돌리면, 연결 → 구독 거부 → 끊김이 1초 간격으로 끝없이 반복된다 (이슈 #94).
 */
const STABLE_MS = 30_000
/** 정상이 되기 전에 서버가 사유 없이(모르는 코드로) 닫는 일이 이만큼 연달아 생기면 멈춘다 (specs/world.md의 구독 거부). */
const MAX_SERVER_REJECTS = 3
/** Spring이 ERROR 프레임 뒤에 연결을 닫을 때 쓰는 close 코드 (PROTOCOL_ERROR). 네트워크 끊김(1006)과 구분한다. */
const CLOSE_PROTOCOL_ERROR = 1002
/** 섬 채널. 그 섬 접근이 없어지면(4006) 그 섬 채널은 다시 구독하지 않는다. */
const ISLAND_TOPIC_PREFIX = '/topic/island/'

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
  /** STABLE_MS 넘게 유지됐는지. */
  stable: boolean
  /** 서버가 ERROR 프레임을 보냈는지 (message 헤더의 코드를 몰라도). */
  errorFrame: boolean
  /** close 이벤트의 코드. 아직 닫히지 않았거나 ERROR 프레임으로 먼저 정리했으면 undefined. */
  closeCode: number | undefined
  /** close 이벤트의 reason. 4006이면 `ISLAND_ACCESS_REVOKED:42`처럼 어느 섬인지 담긴다. */
  closeReason: string | undefined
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
  /** 정상이 되기 전에 서버가 사유 없이 닫은 횟수 (연달아). */
  private serverRejectCount = 0
  /** CONNECT가 사유 없이 거부돼 재발급을 한 번 해 봤는지. */
  private silentRejectRetried = false
  /** 방금 재발급한 토큰으로 연결하는 중인지. 이 연결도 TOKEN_EXPIRED면 재발급을 반복하지 않고 멈춘다 (errors.md: 재발급 후 재시도는 한 번만). */
  private afterRefresh = false
  private retryTimer: ReturnType<typeof setTimeout> | undefined
  private rotateTimer: ReturnType<typeof setTimeout> | undefined
  private stableTimer: ReturnType<typeof setTimeout> | undefined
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
    this.serverRejectCount = 0
    this.silentRejectRetried = false
    this.afterRefresh = false
    // 멈췄다가 사용자가 다시 잇는 것도 다시 연결이다. 화면이 연결 안내를 이어서 보여 준다.
    setStompStatus(useStompStatus.getState().status === 'stopped' ? 'reconnecting' : 'connecting')
    this.open(auth.getToken())
  }

  /**
   * 로그아웃할 때 부른다. 다시 연결하지 않고 기억한 구독도 비운다. 같은 탭에서 다른 사람이 로그인했을 때 앞 사람의 구독이 다시 가지 않게 한다.
   * (다른 탭에서 접속 중 등으로 스스로 멈춘 경우는 구독을 남겨 두어 다시 start하면 이어서 받는다.)
   */
  stop(): void {
    this.auth = null
    this.subscriptions.clear()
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
      stable: false,
      errorFrame: false,
      closeCode: undefined,
      closeReason: undefined,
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
      connection.errorFrame = true
      connection.reason ??= reasonFromErrorMessage(frame.headers['message'])
      // ERROR 프레임을 받으면 서버가 닫기를 기다리지 않고 스스로 정리한다.
      this.handleClosed(connection)
    }
    client.onWebSocketClose = (event: CloseEvent) => {
      connection.closeCode ??= event.code
      connection.closeReason ??= event.reason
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
    this.silentRejectRetried = false
    this.afterRefresh = false
    this.watchStable(connection)
    for (const id of this.subscriptions.keys()) this.subscribeOn(connection, id)
    // 구독을 다시 건 뒤에 번호를 올린다. 쓰는 쪽은 번호가 바뀌면 바로 섬 입장을 보내도 된다.
    setStompConnected()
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
      else if (action.type === 'REFRESH_AND_RECONNECT')
        void this.refreshAndReconnect(connection.token)
      else {
        // 섬 접근이 없어짐(4006): 그 섬 채널 구독만 지운다. 다시 보내면 NOT_ISLAND_MEMBER로 멈춘다.
        // 다른 섬(지금 보는 내 섬 등)의 구독은 남겨 새 연결에 다시 건다. 어느 섬인지 오지 않으면(옛 서버) 섬 채널을 모두 지운다.
        const islandId =
          reason === 'ISLAND_ACCESS_REVOKED' ? closeTargetOf(connection.closeReason) : undefined
        if (reason === 'ISLAND_ACCESS_REVOKED') this.forgetIslandSubscriptions(islandId)
        setStompNotice(action.notice, islandId)
        setStompStatus('reconnecting')
        this.open(this.auth.getToken())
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
      void this.refreshAndReconnect(connection.token)
      return
    }
    if (connection.connected && !connection.stable && this.closedByServer(connection)) {
      // 연결 직후 서버가 사유 없이 닫음: 구독 거부의 ERROR 프레임이 사라졌거나 모르는 코드(INTERNAL_ERROR 등)다.
      // 같은 구독을 계속 보내면 계속 닫히므로 몇 번 뒤 멈춘다.
      this.serverRejectCount++
      if (this.serverRejectCount >= MAX_SERVER_REJECTS) {
        this.stopWith('CONNECT_FAILED')
        return
      }
    }
    // 네트워크 문제(1006 등): 잠시 뒤 다시 연결한다. 간격은 정상 연결(STABLE_MS) 전까지 계속 는다.
    this.retryLater(connection.token)
  }

  /** @param failed 끊긴 연결의 토큰. 로그인 기능이 그새 새 토큰을 받아 두었으면 재발급하지 않고 그것으로 다시 연결한다. */
  private async refreshAndReconnect(failed: AccessToken): Promise<void> {
    const auth = this.auth
    if (!auth) return
    setStompStatus('reconnecting')
    let token: AccessToken | null
    try {
      token = newerToken(auth, failed) ?? (await auth.refresh())
    } catch {
      // 재발급을 기다리는 사이에 stop()됐으면(로그아웃) 다시 연결하지 않는다. 아래 성공 경로와 같은 확인이다.
      if (this.auth !== auth) return
      // 재발급 요청 자체가 실패함 (네트워크): 잠시 뒤 지금 토큰으로 다시 해 본다. 만료면 TOKEN_EXPIRED로 다시 온다.
      this.retryLater(auth.getToken())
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

  private retryLater(token: AccessToken | null): void {
    setStompStatus('reconnecting')
    const delay = Math.min(RETRY_BASE_MS * 2 ** this.retryCount, RETRY_MAX_MS)
    this.retryCount++
    this.retryTimer = setTimeout(() => this.open(this.auth?.getToken() ?? token), delay)
  }

  private scheduleRotation(token: AccessToken): void {
    clearTimeout(this.rotateTimer)
    const delay = expiryOf(token) - ROTATE_BEFORE_EXPIRY_MS - Date.now()
    // 이미 지났으면 하지 않는다. 만료되면 서버가 TOKEN_EXPIRED로 끊어서 재발급한다.
    if (Number.isNaN(delay) || delay <= 0) return
    this.rotateTimer = setTimeout(() => void this.rotate(), delay)
  }

  /**
   * 만료 전에 새 토큰으로 새 연결을 먼저 맺는다. 성공하면 handleConnected가 옛 연결을 닫는다.
   * 로그인 기능도 같은 때쯤 미리 재발급하므로, 그 토큰이 이미 있으면 재발급을 한 번 더 하지 않고 그것을 쓴다.
   */
  private async rotate(): Promise<void> {
    const auth = this.auth
    const current = this.current
    if (!auth || !current || this.candidate) return
    let token: AccessToken | null
    try {
      token = newerToken(auth, current.token) ?? (await auth.refresh())
    } catch {
      return
    }
    if (!token || this.auth !== auth || this.current !== current) return
    // 새 CONNECT 전에 표시한다. 서버는 새 연결을 받는 순간 옛 연결을 REPLACED로 닫는데, 그게 새 연결의 CONNECTED보다 먼저 올 수 있다.
    current.replacing = true
    this.candidate = this.connect(token)
  }

  /** STABLE_MS 넘게 유지되면 정상 연결로 보고 재연결 간격과 거부 횟수를 처음으로 돌린다. */
  private watchStable(connection: Connection): void {
    clearTimeout(this.stableTimer)
    this.stableTimer = setTimeout(() => {
      if (connection !== this.current || connection.closed) return
      connection.stable = true
      this.retryCount = 0
      this.serverRejectCount = 0
    }, STABLE_MS)
  }

  /** 서버가 닫았는지 (ERROR 프레임을 받았거나 PROTOCOL_ERROR로 닫힘). 네트워크 끊김은 아니다. */
  private closedByServer(connection: Connection): boolean {
    return connection.errorFrame || connection.closeCode === CLOSE_PROTOCOL_ERROR
  }

  /** 그 섬의 채널 구독을 잊는다. islandId가 없으면 섬 채널을 모두 잊는다. */
  private forgetIslandSubscriptions(islandId: number | undefined): void {
    const prefix =
      islandId === undefined ? ISLAND_TOPIC_PREFIX : `${ISLAND_TOPIC_PREFIX}${islandId}/`
    for (const [id, entry] of this.subscriptions) {
      if (entry.destination.startsWith(prefix)) this.subscriptions.delete(id)
    }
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
    clearTimeout(this.stableTimer)
    this.retryTimer = undefined
    this.rotateTimer = undefined
    this.stableTimer = undefined
  }
}
