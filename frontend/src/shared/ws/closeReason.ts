/**
 * 서버가 WebSocket 연결을 끊거나 CONNECT를 거부한 사유와, 그때 프론트가 할 일 (specs/world.md의 연결 종료 사유 코드 표).
 *
 * 사유를 모른 채 "끊기면 무조건 재연결"하면 두 탭이 서로 밀어내며 재연결을 반복하고, 정지된 사람도 계속 접속을 시도한다.
 * 그래서 사유마다 할 일을 이 표 한 곳에서 정한다.
 */

/** 서버가 보내는 사유 코드. 백엔드 WsCloseReason, specs/errors.md와 같은 이름이다. */
export type WsReason =
  | 'TOKEN_EXPIRED'
  | 'TOKEN_INVALID'
  | 'REPLACED'
  | 'OTHER_DEVICE_LOGIN'
  | 'LOGGED_OUT'
  | 'ISLAND_ACCESS_REVOKED'
  | 'ACCOUNT_SUSPENDED'
  | 'FORCE_DISCONNECTED'
  | 'NOT_ISLAND_MEMBER'
  /** 허용되지 않은 주소로 구독·전송함 (패턴 주소, /queue 직접 구독 등). 정상 화면에서는 생기지 않는 프론트 버그라 다시 해도 같다. */
  | 'ACCESS_DENIED'

/** 연결을 멈춘 이유. 화면(로그인 화면으로 보내기, 안내 문구)은 이 값을 보고 앱이 정한다. */
export type StopReason =
  | 'LOGIN_REQUIRED'
  | 'REPLACED'
  | 'OTHER_DEVICE_LOGIN'
  | 'ACCOUNT_SUSPENDED'
  | 'FORCE_DISCONNECTED'
  | 'NOT_ISLAND_MEMBER'
  | 'ACCESS_DENIED'
  /**
   * CONNECT가 사유 없이 두 번 거부됨 (재발급 후에도), 또는 연결 직후 서버가 사유 없이(모르는 코드로) 닫는 일이 연달아 반복됨.
   * 같은 구독이 계속 거부되는 경우라 더 시도하지 않는다.
   */
  | 'CONNECT_FAILED'

/** 연결은 다시 하지만 화면에 알려야 하는 일. */
export type StompNotice = 'ISLAND_ACCESS_REVOKED'

export type NextAction =
  | { type: 'REFRESH_AND_RECONNECT' }
  | { type: 'RECONNECT'; notice: StompNotice }
  | { type: 'STOP'; stopReason: StopReason }

/** 연결 중에 서버가 끊을 때 close 프레임에 담아 보내는 코드. */
const CLOSE_CODES: Record<number, WsReason> = {
  4001: 'TOKEN_EXPIRED',
  4002: 'TOKEN_INVALID',
  4003: 'REPLACED',
  4004: 'OTHER_DEVICE_LOGIN',
  4005: 'LOGGED_OUT',
  4006: 'ISLAND_ACCESS_REVOKED',
  4007: 'ACCOUNT_SUSPENDED',
  4008: 'FORCE_DISCONNECTED',
}

const KNOWN_REASONS: ReadonlySet<string> = new Set<WsReason>([
  ...Object.values(CLOSE_CODES),
  'NOT_ISLAND_MEMBER',
  'ACCESS_DENIED',
])

/**
 * close reason의 `:` 뒤 대상 번호. 4006은 `ISLAND_ACCESS_REVOKED:42`처럼 어느 섬에서 빠졌는지 담는다 (specs/world.md 연결 종료 사유 코드).
 * 대상이 없거나(옛 서버) 숫자가 아니면 undefined.
 */
export function closeTargetOf(reason: string | undefined): number | undefined {
  const target = reason?.split(':')[1]
  return target !== undefined && /^\d+$/.test(target) ? Number(target) : undefined
}

/** close 코드에서 사유를 찾는다. 1006(네트워크 끊김)처럼 사유가 없는 코드는 undefined. */
export function reasonFromCloseCode(code: number): WsReason | undefined {
  return CLOSE_CODES[code]
}

/**
 * CONNECT·구독 거부 때 오는 ERROR 프레임의 message 헤더에서 사유를 찾는다.
 * INTERNAL_ERROR처럼 이 표에 없는 코드는 사유가 없는 것으로 보고 잠시 뒤 다시 연결한다 (반복되면 연결 관리 쪽에서 멈춘다).
 */
export function reasonFromErrorMessage(message: string | undefined): WsReason | undefined {
  return message !== undefined && KNOWN_REASONS.has(message) ? (message as WsReason) : undefined
}

/**
 * 사유별 다음 행동. REPLACED는 "내가 교체 중인 연결"이면 무시해야 해서, 그 판단은 연결 관리 쪽에서 먼저 한다.
 */
export function nextActionFor(reason: WsReason): NextAction {
  switch (reason) {
    case 'TOKEN_EXPIRED':
      return { type: 'REFRESH_AND_RECONNECT' }
    case 'TOKEN_INVALID':
    case 'LOGGED_OUT':
      return { type: 'STOP', stopReason: 'LOGIN_REQUIRED' }
    case 'REPLACED':
      return { type: 'STOP', stopReason: 'REPLACED' }
    case 'OTHER_DEVICE_LOGIN':
      return { type: 'STOP', stopReason: 'OTHER_DEVICE_LOGIN' }
    case 'ISLAND_ACCESS_REVOKED':
      return { type: 'RECONNECT', notice: 'ISLAND_ACCESS_REVOKED' }
    case 'ACCOUNT_SUSPENDED':
      return { type: 'STOP', stopReason: 'ACCOUNT_SUSPENDED' }
    case 'FORCE_DISCONNECTED':
      return { type: 'STOP', stopReason: 'FORCE_DISCONNECTED' }
    case 'NOT_ISLAND_MEMBER':
      return { type: 'STOP', stopReason: 'NOT_ISLAND_MEMBER' }
    case 'ACCESS_DENIED':
      return { type: 'STOP', stopReason: 'ACCESS_DENIED' }
  }
}
