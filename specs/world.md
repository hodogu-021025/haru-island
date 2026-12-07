# ② 멀티플레이 이동 동기화

> **담당: kpj9218** · 팀장의 설계에서 이 기능 부분을 옮긴 문서입니다. 설계를 바꿔야 하면 팀장과 상의한 뒤 이 파일을 PR로 고칩니다. 코드 규칙은 [CONVENTIONS.md](../CONVENTIONS.md)에 있습니다.

## 보내는 쪽 (내 아바타)
- **움직이는 동안 초당 10회**(100ms 간격)만 보냅니다. `useFrame`(초당 60회)에서 매번 보내지 않도록 마지막 전송 시각을 기준으로 간격을 둡니다.
- **멈추는 순간에는 간격을 무시하고 즉시 1회** 보냅니다. 최종 정지 좌표와 `animState: "IDLE"`을 담습니다. 이걸 100ms 간격에 묶어두면 다른 사람 화면에서 아바타가 실제 위치에서 조금 어긋난 채 멈추거나 제자리걸음을 할 수 있습니다.
- 멈춰 있는 동안에는 보내지 않습니다. 동작(`animState`)이 바뀔 때만 즉시 1회 보냅니다.
- 매 전송마다 1씩 늘어나는 `seq`를 붙입니다.

```json
// SEND /app/island/{islandId}/move
{ "seq": 1042, "x": 12.3, "z": -4.1, "rotY": 1.57, "animState": "WALK" }
```

좌표 단위는 미터입니다. 3D 장면은 1단위 = 1m로 그리고(지형 모델은 2배, 캐릭터는 2.5배로 키워 아바타 키 약 1.8m), `x`·`z`는 땅 위 위치, `rotY`는 라디안입니다. 아래의 "5m 이상"이나 다른 명세의 거리도 같은 단위입니다.

`userId`는 보내지 않습니다. 서버가 WebSocket 연결의 인증 정보에서 꺼내 붙입니다. 클라이언트가 보낸 값을 그대로 믿으면 다른 사람인 척할 수 있습니다.

> **`seq`가 필요한 이유**: 하나의 WebSocket 연결 안에서는 TCP라서 메시지 순서가 바뀌지 않습니다. 하지만 재연결(토큰 만료 전 선제 재연결 등) 직후에는 이전 연결의 늦은 메시지와 새 연결의 메시지가 섞일 수 있습니다. 받는 쪽은 **`seq`가 마지막으로 처리한 값보다 클 때만** 목표 좌표를 갱신합니다. 재연결하면 `seq`를 0으로 되돌리지 않고 이어서 씁니다.

## 서버
- 받은 좌표를 **접속자별 마지막 좌표**로 메모리에 저장합니다 (DB 저장 없음).
- `userId`를 붙여 `/topic/island/{islandId}/move`로 전달합니다.
- 이동 메시지의 `{islandId}`가 보낸 사람이 **지금 들어가 있는 섬**이 아니면 버립니다 ([섬 입장](island.md#island-enter)).
- 섬에 들어온 직후에는 그 섬 접속자 전원의 마지막 좌표를 한 번에 내려줘서, 새로 들어온 사람도 다른 사람 위치를 바로 볼 수 있게 합니다.
- 서버는 `seq`로 거르지 않고 마지막에 받은 좌표를 저장합니다. 새로고침하면 프론트의 `seq`가 처음부터 다시 시작할 수 있어서, 서버가 거르면 그 사람의 이동이 한동안 막힙니다. 늦게 온 옛 좌표는 받는 쪽이 `seq`로 거릅니다.
- 본문이 잘못되면(값 빠짐, 무한대 같은 숫자 아닌 좌표, `animState`가 대문자·밑줄 1~20자가 아님) 연결은 유지하고 `/user/queue/errors`로 `INVALID_INPUT`을 보냅니다.

```json
// /topic/island/{islandId}/move (서버 → 그 섬 구독자)
{ "userId": 7, "seq": 1042, "x": 12.3, "z": -4.1, "rotY": 1.57, "animState": "WALK" }
```

**섬 입장 스냅샷** ([섬 입장](island.md#island-enter)): 들어온 사람에게만 한 번 보냅니다. 프론트는 `/user/queue/island/snapshot`을 먼저 구독한 뒤 입장 메시지(`/app/island/{islandId}/enter`, 본문 `{}`)를 보냅니다.

```json
// /user/queue/island/snapshot
{
  "islandId": 3,
  "users": [
    { "userId": 7, "seq": 1042, "x": 12.3, "z": -4.1, "rotY": 1.57, "animState": "WALK" },
    { "userId": 9, "seq": null, "x": null, "z": null, "rotY": null, "animState": null }
  ],
  "theme": null,
  "serverTime": "2026-12-07T03:00:00Z"
}
```

- `users`에는 들어온 사람 자신도 있습니다. 프론트는 자기 `userId`를 빼고 그립니다.
- 들어온 뒤 아직 움직이지 않은 사람은 `userId` 말고 모두 `null`입니다. 기본 위치에 그립니다.
- `theme`은 상점 아이템이 생기기 전이라 지금은 항상 `null`(기본 테마)입니다. 착용 아이템(캐릭터)은 [섬 꾸미기 설계](shop.md) 때 형식을 정해 넣습니다. 그 전까지 다른 사람 아바타는 기본 캐릭터로 그립니다.
- 멤버가 아닌 섬에 입장하려 하면 연결은 유지하고 `/user/queue/errors`로 `NOT_ISLAND_MEMBER`를 보냅니다. 섬에서 막 내보내져 화면이 아직 바뀌지 않았을 때처럼 정상 사용 중에도 생길 수 있기 때문입니다. 섬 채널(`/topic/island/{islandId}/...`) **구독**은 정상 프론트에서 생기지 않는 위반이라 ERROR로 연결을 닫습니다 ([에러 응답](errors.md#errors)).

## 받는 쪽 (다른 아바타)
- 받은 좌표로 바로 순간이동시키지 않고, 매 프레임 목표 좌표로 **보간(lerp)**해서 부드럽게 움직입니다.
- **1초 넘게 메시지가 없었거나 목표 좌표와 거리 차이가 크면**(예: 5m 이상) 보간하지 않고 바로 맞춥니다. 탭을 전환했다 돌아왔을 때 아바타가 섬을 가로질러 미끄러지는 걸 막기 위해서입니다.
- 아바타는 Zustand의 접속자 목록(`userId → 목표 좌표, animState, seq`)을 기준으로 렌더링합니다. 목록에서 빠지면 아바타도 바로 사라집니다 (아래 입장·퇴장 참고).
- 컴포넌트는 **누가 있는지(`userId` 목록)만 구독**하고, 목표 좌표는 `useFrame` 안에서 `getState()`로 읽습니다. 좌표까지 구독하면 이동 메시지가 올 때마다(1명당 초당 10회) 아바타가 다시 렌더링됩니다 ([공통 코드 규칙](../CONVENTIONS.md#code-rules)).

<a id="presence"></a>
## 입장·퇴장과 좌표 정리
입장·퇴장 판단은 [아래 서버 세션 관리 규칙](#ws-session)(사용자당 세션 1개, **5초 퇴장 대기 타이머**)을 그대로 따릅니다. 좌표 맵의 생명주기를 여기에 맞춥니다. 어느 섬에 알릴지는 [섬 입장](island.md#island-enter)으로 정해집니다.

| 시점 | 서버 | 프론트 |
|---|---|---|
| 섬 입장 확정 (입장 메시지를 받았고, 같은 섬의 퇴장 대기 타이머가 없음) | 좌표 맵에 추가, `/topic/island/{islandId}/presence`로 `JOIN` 발행 | 접속자 목록에 추가 → 아바타 마운트 |
| 끊김 (5초 대기 중) | 좌표는 **그대로 둠** | 아바타 그대로 둠 (잠깐 끊겼다 붙는 경우 깜빡임 방지) |
| 5초 안에 재접속 | 타이머 취소, 좌표 유지 | 변화 없음 |
| 퇴장 확정 (5초 경과, 다른 섬으로 이동, 또는 로그아웃·다른 기기 로그인·Refresh Token 재사용 감지·섬에서 나감/내보내짐·계정 정지·강제 로그아웃·강제 접속 종료로 서버가 닫음, 섬장 탈퇴로 섬이 사라짐) | 좌표 맵에서 **`remove()`**, `LEAVE` 발행 | 접속자 목록에서 제거 → 아바타 **즉시 언마운트** |

```json
// /topic/island/{islandId}/presence
{ "type": "JOIN", "userId": 7 }
{ "type": "LEAVE", "userId": 7 }
```

- 4단계부터는 퇴장 확정 때 LiveKit 방에서도 내보냅니다 (`removeParticipant`, [⑤ 토큰 발급](media.md#lv-token)).
- 좌표 맵에서 지우는 곳은 **퇴장 확정 처리 한 곳**으로 모읍니다. 여러 곳에서 지우면 빠뜨리기 쉽고, 빠진 항목은 메모리에 남는 "유령 좌표"가 되어 신규 접속자에게 유령 아바타로 보입니다.
- 네트워크가 끊기거나 탭이 강제 종료되면 DISCONNECT가 바로 오지 않습니다. **STOMP heartbeat**(예: 10초)를 켜서 서버가 죽은 연결을 감지하게 합니다.

## 신뢰 범위
친구끼리 쓰는 서비스라 **이동 좌표는 클라이언트를 믿습니다.** 다만 좌표를 근거로 비공개 권한을 줄 때(근접 채팅 대상, 프라이빗 존 입장)는 서버가 가진 좌표로 다시 판단합니다.

---

## WebSocket 연결 인증과 세션 규칙

```
프론트 ──(STOMP CONNECT 프레임 헤더에 Access Token)──▶ /ws
                                                      ├─ 연결 시점에 JWT 검증 ──(실패)──▶ 연결 거부 (TOKEN_EXPIRED / TOKEN_INVALID)
                                                      ├─ Redis에 suspended:{userId} 있음 ──▶ 연결 거부 (ACCOUNT_SUSPENDED)
                                                      ├─ 강제 로그아웃(권한 회수·탈퇴) 전에 발급된 토큰 ──▶ 연결 거부 (TOKEN_INVALID)
                                                      ├─ Redis에 현재 familyId가 없거나 토큰의 familyId와 다름 ──▶ 연결 거부 (TOKEN_EXPIRED)
                                                      └─ 세션에 userId 기록 → 이후 섬 입장 메시지로 섬에 들어감
```

**연결한 뒤의 프레임**
- `CONNECT` 대신 `STOMP` 프레임으로 연결해도 같은 검사를 합니다 (STOMP 1.1부터 둘 다 연결 명령입니다).
- 구독·보내기는 연결 검사를 통과한 연결에서만 받습니다.
- 클라이언트는 **`/app/...`으로만 보낼 수 있습니다.** `/topic`·`/queue`·`/user`로 직접 보내면 ERROR `ACCESS_DENIED`로 연결을 끊습니다. 직접 보내기를 받으면 브로커가 구독자에게 그대로 전달해서, 보낸 사람(`userId`)을 속인 메시지를 만들 수 있기 때문입니다. 구독자에게 가는 메시지는 서버 코드만 발행합니다 ([security.md](security.md)).

**정지·강제 로그아웃을 familyId보다 먼저 확인하는 이유**: 정지와 강제 로그아웃은 Redis의 로그인 기록(`refresh:{userId}`)을 지웁니다 ([관리자](admin.md#admin)). familyId를 먼저 보면 이때도 `TOKEN_EXPIRED`가 되어, 프론트는 재발급부터 시도하고 정지 안내 없이 로그인 화면으로 갑니다.

**CONNECT 때 familyId를 확인하는 이유**: Access Token은 로그아웃하거나 다른 기기에서 로그인한 뒤에도 만료(최대 30분)까지 유효합니다. 확인하지 않으면 밀려난 기기(또는 탈취된 토큰)가 그 토큰으로 다시 CONNECT해서 **지금 쓰는 기기의 연결을 `REPLACED`로 끊을 수 있습니다.** REST와 달리 WebSocket은 연결할 때 한 번만 확인하면 되므로 Redis 조회 부담이 없습니다. 사유는 `TOKEN_EXPIRED`로 줍니다. 프론트가 재발급을 시도해서, 같은 브라우저의 다른 탭에서 다시 로그인한 경우면 새 토큰으로 붙고, 밀려난 기기면 재발급이 401이라 로그인 화면으로 갑니다.

**Redis를 읽지 못하면 familyId·정지 확인을 건너뛰고 연결을 받습니다.** REST의 정지·강제 로그아웃 확인과 같은 방향입니다. 막으면 Redis 장애가 곧 실시간 기능 전체의 장애가 됩니다. 장애 동안에는 밀려난 기기가 남은 토큰(최대 30분)으로 다시 연결할 수 있지만, 그동안은 로그인·재발급도 되지 않아 새 토큰이 나오지 않습니다.

구현은 로그인 기능(`auth`)이 `common.websocket.StompTokenVerifier`를 구현해 둡니다. 지금 familyId가 로그인 기능의 Refresh Token 저장소(`refresh:{userId}`)에 있기 때문입니다.

어느 섬에 들어갈지는 CONNECT가 아니라 **섬 입장 메시지**(`/app/island/{islandId}/enter`)로 정합니다 ([섬 입장](island.md#island-enter)).

브라우저 WebSocket은 최초 HTTP 연결(handshake)에 `Authorization` 헤더를 붙일 수 없습니다. 그래서 토큰은 **STOMP CONNECT 프레임의 헤더**(`Authorization: Bearer {Access Token}`, REST와 같은 형식)에 담고, 서버는 `ChannelInterceptor`에서 CONNECT 메시지를 받을 때 검증합니다.

**연결 중 Access Token이 만료되면 연결을 끊습니다.**

```
연결 시: 세션에 토큰 만료 시각 저장
   │
   ├─ 메시지(SEND·SUBSCRIBE)를 받을 때마다 + 1분마다 만료 시각 확인 ──(만료)──▶ 서버가 연결 종료
   │     (메시지를 보내지 않고 가만히 있는 사용자도 끊기게 하려면 주기적 확인이 필요)
   │
프론트: TOKEN_EXPIRED로 끊기면 ──▶ POST /api/auth/refresh ──▶ 새 Access Token으로 다시 CONNECT
                                          └─ 401 ──▶ 로그인 화면
```

**연결 종료 사유 코드**

서버가 연결을 끊는 이유는 여러 가지이고, 이유마다 프론트가 해야 할 일이 다릅니다. 이유를 모르면 프론트는 무조건 재연결을 시도하게 되고, 다른 탭이나 다른 기기와 서로 밀어내는 루프가 생깁니다. 그래서 서버는 끊을 때 사유 코드를 함께 보냅니다.

| close 코드 | 사유 코드 | 상황 | 프론트 동작 |
|---|---|---|---|
| 4001 | `TOKEN_EXPIRED` | 연결 중 Access Token 만료, 또는 CONNECT 시 만료된 토큰·예전 로그인의 토큰(familyId 불일치) | 재발급 후 재연결 |
| 4002 | `TOKEN_INVALID` | CONNECT 시 토큰 없음·위조 | 로그인 화면 |
| 4003 | `REPLACED` | 같은 사용자의 새 연결이 들어옴 | 직접 교체 중인 연결이면 무시, 아니면 "다른 탭에서 접속 중입니다" 표시 (재연결 안 함) |
| 4004 | `OTHER_DEVICE_LOGIN` | 다른 기기에서 로그인함 | "다른 기기에서 로그인되었습니다" + 로그인 화면 |
| 4005 | `LOGGED_OUT` | 로그아웃, 재사용 감지, 강제 로그아웃(권한 회수·탈퇴) | 로그인 화면 |
| 4006 | `ISLAND_ACCESS_REVOKED` | 섬에서 나감 또는 섬장이 내보냄 ([섬과 멤버](island.md#island)) | 내 섬으로 이동해 다시 연결 |
| 4007 | `ACCOUNT_SUSPENDED` | 관리자가 계정을 정지함 ([관리자](admin.md#admin)) | 정지 안내 + 로그인 화면 (재연결 안 함) |
| 4008 | `FORCE_DISCONNECTED` | 관리자가 접속을 강제로 종료함 ([강제 접속 종료](admin.md#force-logout)). 로그인은 유지 | "관리자에 의해 접속이 종료되었습니다" 표시 (재연결 안 함, 새로고침하면 다시 접속) |

네트워크 문제로 사유 코드 없이 끊기면(close 코드 1006 등) 몇 초 뒤 재연결을 시도합니다.

**사유 코드 전달 방식**

STOMP ERROR 프레임을 보낸 직후 서버가 바로 세션을 닫으면, ERROR 프레임이 클라이언트에 닿기 전에 연결이 끊겨 사유 코드가 사라질 수 있습니다. "ERROR 프레임 후 100~200ms 기다렸다 닫기"는 네트워크 상황에 따라 여전히 실패할 수 있어서 쓰지 않고, 다음처럼 처리합니다.

| 상황 | 전달 방식 |
|---|---|
| 연결 중에 서버가 끊음 (`TOKEN_EXPIRED`, `REPLACED`, `OTHER_DEVICE_LOGIN`, `LOGGED_OUT`, `ISLAND_ACCESS_REVOKED`, `ACCOUNT_SUSPENDED`, `FORCE_DISCONNECTED`) | **WebSocket close 프레임의 코드(4001~4008)와 reason**에 담아 `session.close(new CloseStatus(4003, "REPLACED"))`처럼 닫습니다. close 프레임은 연결의 마지막 프레임이라 앞의 메시지보다 먼저 사라지지 않고, 프론트는 `onWebSocketClose(event)`의 `event.code`로 바로 읽습니다 |
| CONNECT 거부 (`TOKEN_EXPIRED`, `TOKEN_INVALID`, `ACCOUNT_SUSPENDED`) | `ChannelInterceptor`에서 예외를 던지면 Spring이 ERROR 프레임을 보내고 연결을 닫습니다. `StompSubProtocolErrorHandler`를 커스텀해서 ERROR 프레임의 `message` 헤더에 사유 코드를 넣습니다 |

프론트는 ERROR 프레임(`onStompError`)과 close 이벤트(`onWebSocketClose`) **둘 다** 처리하고, 먼저 받은 사유 코드를 씁니다. ERROR 프레임을 받으면 서버가 닫기를 기다리지 않고 스스로 연결을 정리합니다.

CONNECT 거부 경로는 Spring이 ERROR 프레임을 보내자마자 닫기 때문에 같은 유실 가능성이 남아 있습니다. 그래서 **CONNECT 직후 사유 코드 없이 끊기면** 프론트는 재발급을 한 번 시도하고 다시 CONNECT합니다. 재발급이 401이면 로그인 화면으로 보내고, 재연결도 실패하면 더 시도하지 않습니다.

**프론트의 `REPLACED` 판별**

선제 재연결 중인지는 **연결(클라이언트 인스턴스)마다** 표시합니다. 전역 플래그 하나(`isRotating = true`)로 판별하면, 재연결하는 사이에 다른 탭이 접속해서 **새 연결**이 `REPLACED`를 받았을 때도 무시해 버리는 문제가 생깁니다.

```
선제 재연결 시작 ──▶ 기존 연결에 "교체 예정" 표시 → 새 연결 CONNECT
                                                    └─ 성공 ──▶ 기존 연결 DISCONNECT

REPLACED 수신 ──▶ 받은 연결이 "교체 예정"인가?
                    ├─ 예 ──▶ 무시 (내가 교체한 것)
                    └─ 아니오 ──▶ "다른 탭에서 접속 중입니다" 표시, 재연결 안 함
```

끊길 때마다 화면에서 "○○님 퇴장 → 입장"이 깜빡이지 않게, **프론트는 만료 1~2분 전에 미리 재발급하고 재연결**합니다.

<a id="ws-session"></a>
**서버 세션 관리 규칙**

입장·퇴장 알림과 아바타 좌표 정리는 이 규칙을 따릅니다 ([위 입장·퇴장과 좌표 정리](#presence) 참고).

서버는 `userId → 현재 WebSocket 세션` 매핑을 하나만 유지합니다 (사용자 1명 = 연결 1개).

```
새 CONNECT 인증 성공
   ├─ 매핑에 같은 userId의 기존 세션이 있음 ──▶ 서버가 기존 세션을 REPLACED로 닫음
   ├─ 매핑을 새 세션으로 교체
   └─ 퇴장 대기 타이머가 있으면 취소 (5초 안에 다시 붙음 → 입장 알림 안 보냄)
      (입장 알림은 섬 입장 메시지를 받을 때 그 섬에 보냄. 같은 섬의 타이머가 없었을 때만)

DISCONNECT 발생 (프론트 종료, 네트워크 끊김, 서버가 닫음)
   ├─ 매핑의 현재 세션이 끊긴 그 세션임 ──▶ 매핑 제거 + 5초 퇴장 대기 타이머 시작
   │                                         → 5초 안에 재접속 없으면 "○○님 퇴장"
   └─ 매핑이 이미 새 세션으로 바뀜 ──────▶ 아무것도 하지 않음 (재연결로 밀려난 세션)

로그아웃·다른 기기 로그인·재사용 감지·섬에서 나감/내보내짐·계정 정지·강제 로그아웃(권한 회수·탈퇴)·강제 접속 종료로
서버가 닫는 경우는 타이머 없이 바로 "○○님 퇴장"
```

퇴장 대기 타이머가 없으면, 끊겼다가 5초 안에 다시 붙을 때 퇴장 알림은 안 갔는데 입장 알림만 한 번 더 가게 됩니다.

- **프론트의 DISCONNECT에 의존하지 않습니다.** 네트워크가 끊기거나 탭이 강제 종료되면 DISCONNECT가 오지 않을 수 있으므로, 새 연결이 들어오면 서버가 기존 세션을 직접 닫습니다. 그래야 세션이 누수되지 않습니다.
- **프론트는 새 연결을 먼저 맺고 기존 연결을 닫습니다.** 새 CONNECT 성공을 확인한 뒤 기존 연결에 DISCONNECT를 보냅니다. 서버도 위 규칙으로 기존 세션을 닫기 때문에 둘 중 하나가 실패해도 세션이 남지 않습니다.
- 퇴장 알림은 "매핑의 현재 세션이 끊긴 그 세션일 때"만 보내므로, 선제 재연결이나 토큰 만료로 끊었다가 다시 붙을 때 깜빡이지 않습니다.
- 다른 기기에서 로그인하거나 Refresh Token 재사용이 감지됐을 때도 이 매핑으로 기존 세션을 찾아 닫습니다.
- **같은 사용자가 탭을 두 개 열면** 나중에 연 탭이 연결을 가져가고 먼저 연 탭은 끊깁니다 (가상오피스에 아바타는 1개). 끊긴 탭에는 "다른 탭에서 접속 중입니다"를 보여주고 자동으로 재연결하지 않습니다. 그렇지 않으면 두 탭이 서로 밀어내며 재연결을 반복합니다.
- 서버가 1대일 때는 매핑을 메모리(`ConcurrentHashMap`)에 둡니다. AWS에서 **서버를 여러 대로 늘리면** 다른 서버에 붙은 세션은 닫을 수 없으므로, 매핑을 Redis에 두고 서버 간에는 Redis Pub/Sub나 외부 메시지 브로커로 "이 세션 닫아라" 신호를 보내야 합니다.

**구현 위치와 다른 기능이 연결을 끊는 방법**

- 다른 기능은 **`WorldFacade.disconnect(userId, 사유)`만** 부릅니다. 쓸 수 있는 사유는 `OTHER_DEVICE_LOGIN`·`LOGGED_OUT`(로그인), `ISLAND_ACCESS_REVOKED`(섬), `ACCOUNT_SUSPENDED`·`FORCE_DISCONNECTED`(관리자)입니다. 만료·교체·토큰 오류는 world가 스스로 판단하므로 넘기면 거부합니다. 섬에 들어가 있었으면 퇴장 대기 없이 바로 `LEAVE`가 갑니다 (연결이 이미 끊겨 퇴장 대기 중이어도). 연결도 섬도 없으면 아무 일도 하지 않습니다.
- DB를 바꾸는 일과 함께라면 [커밋 뒤에](../CONVENTIONS.md#after-commit) `@TransactionalEventListener(phase = AFTER_COMMIT)`에서 부릅니다.
- 서버가 일부러 끊을 때(`disconnect`)는 매핑을 먼저 지우고 닫으므로, 뒤따르는 끊김은 "이미 정리된 연결"로 보고 퇴장 대기 없이 처리합니다. 토큰 만료(4001)는 매핑을 남긴 채 닫아서 일반 끊김처럼 5초 퇴장 대기를 거칩니다 (재발급 뒤 곧 다시 붙으므로).
- 코드: 매핑·`REPLACED`·1분 만료 확인은 `world/service/StompSessionRegistry`, 메시지마다 만료 확인은 `common/websocket/StompAuthChannelInterceptor`, 사유 코드로 닫기는 `common/websocket/WebSocketSessions`.
- 코드: 접속자·마지막 좌표·5초 퇴장 대기는 `world/service/IslandPresence`(지우는 곳은 여기 한 곳), 섬 입장과 스냅샷은 `world/service/IslandEnterService`, 메시지 받는 곳은 `world/controller/IslandStompController`, 섬 채널 구독 확인은 `world/service/IslandSubscriptionGuard`(common의 `StompSubscriptionGuard` 구현).
- `@MessageMapping`에서 난 예외는 `common/websocket/StompMessageExceptionHandler`가 REST와 같은 에러 응답 형식으로 보낸 연결의 `/user/queue/errors`에 보냅니다. 채팅 등 다른 STOMP 핸들러도 `BusinessException`만 던지면 됩니다.
