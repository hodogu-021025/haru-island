<a id="island"></a>
# ⑥ 섬과 멤버

> **담당: donggu1121** · 팀장의 설계에서 이 기능 부분을 옮긴 문서입니다. 설계를 바꿔야 하면 팀장과 상의한 뒤 이 파일을 PR로 고칩니다. 코드 규칙은 [CONVENTIONS.md](../CONVENTIONS.md)에 있습니다.

## 규칙
- 회원가입하면 **내 섬이 자동으로 생깁니다.** 자체 가입과 구글 가입 모두 회원 생성과 **같은 트랜잭션**에서 만듭니다. 가입 코드가 발행하는 `UserSignedUpEvent`를 섬 기능의 리스너가 받아 만듭니다 ([받는 법](users.md#signup-event)). 이름 기본값은 "{닉네임}의 섬"입니다. 섬장은 내 섬을 지우거나 나갈 수 없고, 관리자도 섬을 지우지 않습니다. 섬은 **섬장이 탈퇴할 때만** 함께 삭제됩니다 (아래 "탈퇴하면").
- 한 사람이 속할 수 있는 섬은 **내 섬 1개 + 초대받은 섬 1개**가 최대입니다.
- 섬 하나의 인원은 **섬장 포함 최대 6명**입니다.
- **내 섬에 섬원이 한 명이라도 있으면** 다른 섬의 초대를 받거나 다른 섬에 속할 수 없습니다.
- 위 규칙에서 따라 나오는 규칙: **다른 섬에 속해 있는 동안에는 내 섬으로 초대를 보낼 수 없습니다.** 보내서 수락되면 "섬원이 있는데 다른 섬에도 속한" 상태가 되기 때문입니다. 내 섬에 친구를 부르려면 먼저 그 섬에서 나옵니다.

그래서 사용자는 항상 아래 세 상태 중 하나입니다.

| 상태 | 내 섬의 섬원 | 다른 섬 소속 | 초대 보내기 | 초대 받기(수락) |
|---|---|---|---|---|
| 혼자 | 없음 | 없음 | 가능 | 가능 |
| 섬장 | 있음 | 없음 | 가능 | **불가** |
| 섬원 | 없음 | 1개 | **불가** | **불가** (이미 1개) |

## 초대 흐름 (확정: 닉네임 또는 초대 링크)
섬장(또는 혼자인 사람)은 두 가지 방법으로 초대할 수 있습니다. 어느 쪽이든 **받는 사람이 직접 수락해야** 멤버가 되고, 수락할 때 같은 규칙으로 검사합니다.

| | 닉네임 초대 | 초대 링크 |
|---|---|---|
| 보내는 법 | 닉네임을 입력 → 그 사람에게 초대 1건 생성 | 링크 생성 → 메신저 등으로 직접 전달 (`https://<배포 주소>/invite/{token}`) |
| 받는 법 | 받은 초대 목록에서 수락 / 거절 / [차단](#invite-block). 접속 중이면 `/user/queue/notifications`로 알림 | 링크를 열면 섬 이름과 섬장 닉네임을 보여주고 수락 버튼 |
| 계정이 없는 사람 | 초대 불가 (닉네임이 없음) | 링크 → 회원가입(또는 구글 가입) → 다시 초대 화면으로 돌아와 수락 |
| 유효기간 | 7일 | 7일. 섬마다 **유효한 링크는 1개**이고, 새로 만들면 이전 링크는 바로 무효 |
| 취소 | 섬장이 대기 중 초대를 취소 | 섬장이 링크를 폐기 |

**수락할 때 검사** (두 방식 공통)
1. 초대·링크가 유효한지 (만료·취소·폐기 여부)
2. 섬 인원이 6명 미만인지
3. 받는 사람이 이미 이 섬의 멤버가 아닌지 (섬장·섬원이 링크를 열었거나, 링크로 먼저 들어온 뒤 닉네임 초대를 수락한 경우)
4. 받는 사람이 초대를 받을 수 있는 상태인지 (위 "혼자" 상태)
5. 초대한 사람이 아직 그 섬의 섬장이고 다른 섬에 속하지 않았는지
6. 통과하면 멤버로 추가하고, 받는 사람이 보낸 **다른 대기 중 초대와 링크는 모두 취소**합니다 (섬원이 되면 초대를 보낼 수 없으므로)

**탈퇴한 회원**은 위 검사 전에 `401 ACCESS_TOKEN_INVALID`로 거절합니다 (닉네임 초대·링크 공통). 수락 요청이 로그인 확인을 지난 뒤 탈퇴가 커밋되면 토큰 막기로는 막을 수 없어서, 회원 행을 잠근 뒤 DB에서 상태를 다시 봅니다 (탈퇴는 받은 닉네임 초대를 취소하지만 링크는 여러 사람이 쓰는 것이라 남음).

<a id="invite-block"></a>
**초대 차단** (같은 섬장이 거절한 사람에게 초대를 거듭 보내 알림을 쏟아 내지 않게)
- 받은 초대의 [차단]을 누르면 그 초대는 거절되고, **그 섬의 닉네임 초대를 24시간 받지 않습니다.** 다른 섬의 초대는 그대로 받습니다.
- 차단된 동안 그 섬장이 초대하면 "혼자"가 아닌 사람과 같은 `409 INVITEE_UNAVAILABLE`("지금은 초대할 수 없는 사용자입니다")입니다. 차단당했다는 사실은 알리지 않습니다. 닉네임 초대 호출 제한도 세지 않습니다 (새 초대를 만들지 않으므로).
- **초대 링크는 막지 않습니다.** 받는 사람이 직접 여는 것이기 때문입니다.
- 차단은 Redis의 `invite:block:{islandId}:{userId}`(TTL 24시간)에 둡니다. 24시간 안에 다시 차단하면 그때부터 다시 24시간입니다. 차단을 미리 풀거나 차단 목록을 보는 화면은 없습니다.
- Redis에 문제가 생기면 [호출 횟수 제한](rate-limit.md)과 같이 막지 않고 넘어갑니다: 차단을 쓰지 못해도 거절은 되고(WARN 로그), 읽지 못하면 차단하지 않은 것으로 봅니다.
- 검사와 오류는 거절과 같습니다: 남의 초대나 없는 초대 `404 NOT_FOUND`, 이미 처리됐거나 만료된 초대 `410 INVITE_EXPIRED` (이때는 차단하지 않음).

**초대 링크 주의점**
- 링크가 퍼질 수 있으므로 **링크만으로 바로 들어오지 않고** 로그인한 사람이 수락해야 들어옵니다. 모르는 사람이 들어오면 섬장이 내보내고 링크를 다시 만들면 됩니다. 인원 상한(6명)도 피해를 제한합니다.
- 토큰은 추측할 수 없는 무작위 값(128비트 이상)을 **base64url**(영문·숫자·`-`·`_`)로 적어 만들고, DB에는 **토큰 해시만** 저장합니다. 토큰에 `.`이 들어가면 CloudFront Function이 `/invite/{token}`을 파일 요청으로 보고 `index.html`로 바꾸지 않아 404가 납니다 (새로고침 404 처리). DB가 새어도 링크를 다시 만들 수 없게 하기 위해서입니다.
- [복사]는 브라우저가 클립보드 권한을 막으면 주소 칸을 선택해 옛 방식(`document.execCommand('copy')`)으로 한 번 더 시도하고, 그래도 안 되면 선택한 채로 두고 Ctrl+C로 복사하라고 알려 줍니다. 주소는 만든 창에서만 볼 수 있어, 복사가 안 된 것을 모르고 창을 닫으면 링크를 다시 만들어야 하기 때문입니다.
- 링크 조회 API는 IP당 호출 횟수를 제한합니다 ([호출 횟수 제한](rate-limit.md#client-ip)).
- `/invite/{token}`은 로그인해야 보는 화면입니다. 로그인하지 않았으면 `/login?next=/invite/{token}`으로 보내고, 로그인·회원가입·구글 로그인 화면이 이 `next`를 이어 받아(구글은 다녀오는 동안 이 탭의 `sessionStorage`에 경로를 적어 둠) 끝나면 링크 화면으로 돌아옵니다. 토큰을 따로 보관하지 않고, 서버 쪽 로그인 흐름은 바꾸지 않습니다. 수락하면 섬 화면으로 가서 초대받은 섬에 들어갑니다.
- 링크 주소가 다른 사이트로 새지 않도록 CloudFront 응답 헤더 정책에 `Referrer-Policy`를 넣습니다 (HSTS를 붙이는 것과 같은 정책, Spring 설정 참고. 관리형 `SecurityHeadersPolicy`의 기본값 `strict-origin-when-cross-origin`이면 다른 사이트에는 경로가 전달되지 않습니다).

## 동시 처리
"섬원이 있으면 다른 섬 불가"와 "6명 상한"은 DB unique 제약으로 표현할 수 없습니다. 그래서 수락·초대·나가기·내보내기를 처리할 때 **그 섬의 `islands` 행을 먼저, 이어서 관련된 두 사람의 `users` 행을 id 순서대로 `SELECT ... FOR UPDATE`로 잠근 뒤** 검사하고 저장합니다. 5명인 섬에 두 사람이 동시에 수락해도 섬 행 잠금 때문에 한 명만 들어갑니다. 잠그는 순서를 고정하는 이유는 두 요청이 서로 반대 순서로 잠가서 멈추는 것(데드락)을 막기 위해서입니다.

<a id="island-members"></a>

## 나가기 · 내보내기
- 섬원은 언제든 나갈 수 있고, 섬장은 섬원을 내보낼 수 있습니다. 내 섬의 마지막 섬원이 나가면 다시 "혼자" 상태가 됩니다.
- 나가거나 내보내진 사람이 **그 섬에 들어가 있으면** 서버가 WebSocket을 **close 4006 `ISLAND_ACCESS_REVOKED`**로 닫습니다 (다른 섬에 있으면 닫지 않고 알림만 보냄). Spring 기본 브로커는 서버가 남의 구독을 취소할 수 없어서, 닫지 않으면 그 섬의 채팅을 계속 받게 됩니다. 프론트는 내 섬으로 이동해 다시 연결합니다. 그 섬 채널을 구독 중이면 다른 섬에 들어가 있어도 닫습니다. 서버는 `WorldFacade.revokeIslandAccess(userId, islandId)`를 부르고, `false`(닫지 않음)면 알림을 보냅니다 ([구현 위치](world.md)). (4단계에서는 LiveKit 방에서도 `removeParticipant`로 내보냄) 연결 종료와 알림은 소속 변경이 **커밋된 뒤** 실행합니다 ([커밋 후 실행 규칙](../CONVENTIONS.md#after-commit)).
- [섬 관리]의 "섬 사람들"에는 나를 뺀 모두에게 [신고]가 붙습니다 (섬장에게는 [내보내기] 옆). 누르면 사용자 신고 창이 섬 관리 창 위에 뜨고, 닫으면 섬 관리로 돌아옵니다 ([신고](admin.md#admin)).
- 섬장이 정지([⑧ 관리자](admin.md#admin))돼도 섬은 그대로 두고 섬원은 계속 씁니다.
- API: `DELETE /api/islands/{islandId}/members/me`(나가기, 섬원만) → `204`. 멤버가 아니거나 없는 섬이면 `403 NOT_ISLAND_MEMBER`, 섬장이면 `409 OWNER_CANNOT_LEAVE`. `DELETE /api/islands/{islandId}/members/{userId}`(내보내기) → `204`. 섬장이 아니면 `403 NOT_ISLAND_OWNER`, 그 섬의 섬원이 아니면(섬장 자신 포함) `404 NOT_FOUND`.
- 소속을 지운 트랜잭션에서 `IslandMemberRemovedEvent(islandId, userId, reason: LEFT | KICKED | ISLAND_DELETED)`(`com.haruisland.island`)를 발행합니다. 실시간 기능이 커밋 뒤에 받아 close 4006 또는 알림을 처리합니다. 나간 사람이 그 섬에 남긴 일정·채팅은 그대로 남습니다.

**탈퇴하면** (탈퇴 처리 자체는 로그인 담당이 만들고, 내 섬을 지우는 메서드를 `IslandFacade`로 제공합니다)
- **섬장이 탈퇴**: 내 섬과 그 섬의 일정·여행 계획·채팅 기록·초대가 모두 삭제되고, 섬원은 섬에서 나가게 됩니다. 섬원은 원래 자기 섬이 있으므로 "혼자" 상태로 돌아갑니다. 그 섬에 들어가 있던 섬원은 close 4006으로 끊기고 내 섬으로 이동합니다. 탈퇴 전 경고 화면에서 섬원 수와 함께 이 사실을 보여 줍니다.
- **섬원이 탈퇴**: 들어가 있던 섬에서 나가는 것과 같고, 그 섬에 남긴 일정·채팅은 "탈퇴한 사용자"로 남습니다.
- 로그인 담당은 탈퇴 트랜잭션 안에서 `IslandFacade.deleteUserData(userId)`를 부릅니다 (상점의 지갑을 잠근 뒤에. 순서는 [auth.md 회원 탈퇴](auth.md#withdrawal)). 섬 행을 id 순서대로 잠근 뒤 섬원으로 속한 섬에서 나가고(`IslandMemberRemovedEvent` `LEFT`), 내 섬을 지우고(DB의 ON DELETE CASCADE로 소속·초대·링크·일정·여행·채팅도 지워짐, 남은 섬원마다 `ISLAND_DELETED`), 받은 대기 중 초대를 취소합니다. 여러 번 불러도 됩니다.

<a id="island-enter"></a>
## 섬 입장 (접속 중인 섬)
WebSocket 연결(CONNECT)만으로는 그 사람이 **어느 섬에 있는지** 알 수 없습니다. 최대 2개 섬에 속할 수 있기 때문입니다. 그래서 섬에 들어가는 단계를 따로 둡니다.

1. 프론트가 CONNECT 후 `SEND /app/island/{islandId}/enter`
2. 서버가 멤버인지 확인 → `userId → 지금 들어가 있는 섬`을 기록
3. 그 섬의 `/topic/island/{islandId}/presence`에 `JOIN` 발행, 들어온 사람에게는 `/user/queue/island/snapshot`으로 현재 접속자·좌표·착용 아이템, 섬 테마, 섬 회의의 현재 상태([회의 알림과 참석](world.md#meeting-attend))와 `serverTime`(섬지기 위치 계산용, [⑨](ai.md#ai-npc))을 한 번에 전달

- **3D 화면은 초대받은 섬이 있으면 그 섬에, 없으면 내 섬에 들어갑니다.** 다른 섬에 속해 있는 동안에는 내 섬에 섬원이 있을 수 없어서(위 규칙), 내 섬에 들어가면 늘 혼자이기 때문입니다. 캘린더·섬 관리·AI 섬지기도 그 섬으로 엽니다.
  - 섬이 둘이면 화면 오른쪽 위 [메뉴]의 [섬 이동]으로 다른 섬에 들어갑니다(입장 메시지를 그 섬으로 다시 보냄). 고른 섬은 그 탭에만 기억하고, 새로고침하면 위 기본으로 돌아갑니다. 지금 섬 이름은 섬이 둘일 때만 띄웁니다.
  - 고른 섬에서 나가거나 내보내지면 기본으로 돌아가고, 내 섬을 고른 사이 새 초대를 받아들이면 그 섬으로 갑니다. 내 섬에 있는 동안 초대받은 섬에서 내보내지면 알림(`ISLAND_REMOVED`)을 받아 섬 목록을 다시 불러와야 [섬 이동]이 사라집니다.
  - 보고 있던 섬에서 내보내지거나 섬장이 탈퇴해 섬이 사라져 내 섬으로 옮겨지면, 왼쪽 위에 섬 이름과 함께 "섬이 사라졌거나 섬에서 나가게 되어 내 섬으로 돌아왔어요"를 띄웁니다. [확인]을 누르거나 다른 섬으로 옮기면 사라집니다. 스스로 나갔을 때는 띄우지 않습니다. 연결이 끊긴 사이에 빠져도 알 수 있게, 연결 알림(4006)이 아니라 내 섬 목록에서 사라졌는지로 판단합니다.
- 아바타는 하나라서 **한 번에 한 섬에만** 들어가 있습니다. 다른 섬에 입장 메시지를 보내면 기존 섬에 `LEAVE`, 새 섬에 `JOIN`을 발행하고 좌표도 옮깁니다 ([입장·퇴장](world.md#presence)).
- 이동·채팅 메시지는 **지금 들어가 있는 섬**으로 보낸 것만 받습니다 ([③ 채팅의 공통 규칙](chat.md)).
- 끊겼다가 5초 안에 다시 붙어 **같은 섬**에 들어오면 `JOIN`을 다시 보내지 않습니다.
- 섬 멤버 여부는 자주 바뀌므로 JWT에 넣지 않고 서버가 DB에서 확인합니다 (필요하면 짧은 캐시).

## 데이터
| 테이블 | 내용 | 제약 |
|---|---|---|
| `islands` | 섬 (`owner_id`, 이름, `theme_item_id`: 적용한 섬 테마, 없으면 기본 테마) | `owner_id` unique (한 사람당 내 섬 1개) |
| `island_members` | 섬 소속 (`island_id`, `user_id`, `role`: `OWNER` / `MEMBER`) | `(island_id, user_id)` unique, **`(user_id, role)` unique** → 내 섬 1개·초대받은 섬 1개까지 DB가 보장 |
| `island_invites` | 닉네임 초대 (`island_id`, 보낸 사람, 받는 사람, 상태, 만료 시각) | 같은 섬·같은 사람에게 대기 중 초대 1개 (PostgreSQL 부분 unique 인덱스: `WHERE status = 'PENDING'`) |
| `island_invite_links` | 초대 링크 (`island_id`, 토큰 해시, 만든 사람, 만료 시각, 폐기 여부) | 토큰 해시 unique. 섬마다 유효한 링크 1개 (부분 unique 인덱스: `WHERE revoked = false`, 새로 만들 때 이전 링크 폐기) |

## API
| 메서드 | 경로 | 하는 일 |
|---|---|---|
| GET | `/api/islands/me` | 내가 속한 섬 목록 (최대 2개) |
| GET | `/api/islands/{islandId}` | 섬 정보와 멤버 목록 (닉네임, 역할). 섬 멤버만 |
| GET | `/api/islands/{islandId}/invites` | 보낸 초대 중 대기 중인 것과 현재 초대 링크 유무 (섬장만. 취소할 대상을 보여 줌) |
| POST | `/api/islands/{islandId}/invites` | 닉네임으로 초대 (섬장만) |
| DELETE | `/api/islands/{islandId}/invites/{inviteId}` | 대기 중 초대 취소 (섬장만) |
| GET | `/api/invites` | 내가 받은 초대 목록 |
| POST | `/api/invites/{inviteId}/accept` · `/decline` · `/block` | 수락 · 거절 · [차단](#invite-block) (거절하고 그 섬의 초대를 24시간 받지 않음) |
| POST | `/api/islands/{islandId}/invite-link` | 초대 링크 생성 (이전 링크 폐기). 토큰 원문은 이 응답에서만 보여줌 (섬장만) |
| DELETE | `/api/islands/{islandId}/invite-link` | 초대 링크 폐기 (섬장만) |
| GET | `/api/invite-links/{token}` | 링크 정보 (섬 이름, 섬장 닉네임, 인원). 로그인 필요, IP 호출 제한 |
| POST | `/api/invite-links/{token}/accept` | 링크로 수락 |
| DELETE | `/api/islands/{islandId}/members/me` | 섬 나가기 |
| DELETE | `/api/islands/{islandId}/members/{userId}` | 섬원 내보내기 (섬장만) |
| PUT | `/api/islands/{islandId}/theme` | 섬 테마 적용 (섬장만, 가진 테마만. [⑦](shop.md#payment)) |

**`GET /api/islands/me` 응답**: 내 섬(`OWNER`)이 먼저, 초대받은 섬(`MEMBER`)이 다음입니다. 프론트는 여기서 섬 번호를 알아 `SEND /app/island/{islandId}/enter`로 들어갑니다. `theme`은 적용한 섬 테마의 이름(상점 테마 코드, 예: `sunset`)이고 `null`이면 기본 테마입니다. 3D 화면이 이 이름으로 하늘·바다·조명 색 묶음을 고르고, 모르는 이름이면 기본 테마로 그립니다. 초대·링크 수락 응답도 같은 모양의 섬 하나입니다.

```json
{ "items": [
  { "islandId": 12, "name": "하루의 섬", "role": "OWNER", "theme": "sunset" },
  { "islandId": 7, "name": "바다의 섬", "role": "MEMBER", "theme": null }
] }
```

**`GET /api/islands/{islandId}` 응답**: 섬 멤버만 볼 수 있고, 아니거나 없는 섬이면 `403 NOT_ISLAND_MEMBER`입니다. 멤버는 섬장이 먼저, 그다음 들어온 순서입니다. `themeItemId`(적용한 테마 아이템 번호, 섬 설정 화면이 적용 중인 아이템을 표시할 때 씀)와 `theme`(그 테마의 이름, 3D 화면이 씀)이 `null`이면 기본 테마입니다. 이름은 상점의 `ShopFacade.themeName`으로 꺼냅니다.

```json
{ "islandId": 12, "name": "하루의 섬", "themeItemId": 5, "theme": "sunset",
  "members": [
    { "userId": 3, "nickname": "하루", "role": "OWNER" },
    { "userId": 8, "nickname": "바다", "role": "MEMBER" }
  ] }
```

**닉네임 초대 응답** (닉네임은 대소문자를 무시하고 찾습니다. `expiresAt`은 보낸 때부터 7일 뒤입니다)

- `POST /api/islands/{islandId}/invites` `{ "nickname": "바다" }` → `201`. 같은 사람에게 이미 유효한 초대가 있으면 새로 만들지 않고 그 초대를 그대로 돌려줍니다. `GET /api/islands/{islandId}/invites`는 같은 모양을 `items`로 감싸 돌려줍니다.

  ```json
  { "inviteId": 41, "userId": 8, "nickname": "바다", "expiresAt": "2026-12-14T03:00:00Z" }
  ```
- `GET /api/invites` (`memberCount`는 지금 섬 인원)

  ```json
  { "items": [
    { "inviteId": 41, "islandId": 12, "islandName": "하루의 섬", "inviterNickname": "하루", "memberCount": 2, "expiresAt": "2026-12-14T03:00:00Z" }
  ] }
  ```
- `POST /api/invites/{inviteId}/accept` → `200` `{ "islandId": 12, "name": "하루의 섬", "role": "MEMBER", "theme": null }`. 거절은 `204`, 차단은 `204`, 취소는 `204`입니다.
- 오류: 섬장이 아니거나 없는 섬 `403 NOT_ISLAND_OWNER`, 없는 닉네임 `404 USER_NOT_FOUND`, 내가 다른 섬 소속 `409 INVITE_NOT_ALLOWED`, 6명 `409 ISLAND_FULL`, 받는 사람이 나 자신이거나 "혼자"가 아님 `409 INVITEE_UNAVAILABLE`, 새 초대를 1분에 10번 넘게 보냄 `429 TOO_MANY_REQUESTS`([호출 횟수 제한](rate-limit.md)). 수락할 때는 위 "수락할 때 검사" 순서대로 `410 INVITE_EXPIRED` → `409 ISLAND_FULL` → `409 INVITEE_UNAVAILABLE`(이미 이 섬 멤버, "이미 이 섬의 멤버입니다") → `409 ISLAND_LIMIT_EXCEEDED`(다른 섬 소속) → `409 OWNER_HAS_MEMBERS`(내 섬에 섬원 있음) → `410 INVITE_EXPIRED`(초대한 사람 상태 바뀜). 이미 처리된 초대를 취소·거절하면 `410 INVITE_EXPIRED`, 남의 초대나 없는 초대는 `404 NOT_FOUND`입니다.

**섬 테마 적용**: `PUT /api/islands/{islandId}/theme` `{ "itemId": 5 }` (기본 테마는 `{ "itemId": null }`) → `204`. 섬장이 아니거나 없는 섬 `403 NOT_ISLAND_OWNER`, 갖지 않은 테마 `404 NOT_FOUND`(상점의 `ShopFacade.ownsTheme`으로 확인). 바뀌면 커밋 뒤 `IslandThemeChangedEvent(islandId, themeItemId, themeName)`을 받아 실시간 기능이 presence 채널로 `THEME`을 보냅니다 ([world.md](world.md#presence), `world/service/IslandThemeListener`). 이미 적용한 테마를 다시 보내면 아무것도 하지 않습니다.

**초대 알림** (`/user/queue/notifications`, 초대가 커밋된 뒤에만 보냄. 접속 중이 아니면 받은 초대 목록에서 봅니다). 프론트는 알림을 받으면 받은 초대 목록을 다시 불러오고, 섬 화면의 [메뉴]와 그 안의 [섬 관리]에 받은 초대 개수를 띄웁니다(0건이면 안 띄움, 10건부터 "9+". `features/island`의 `InviteCountBadge`). 섬 관리 창을 닫고 있어도 초대가 온 것을 알 수 있게 하기 위해서입니다.

```json
{ "type": "ISLAND_INVITE", "inviteId": 41, "islandId": 12, "islandName": "하루의 섬", "inviterNickname": "하루", "expiresAt": "2026-12-14T03:00:00Z" }
```

같은 채널로 섬에서 빠졌을 때의 알림(`ISLAND_REMOVED`, 다른 섬에 있어 연결을 닫지 않은 경우)도 옵니다. 모양은 [world.md의 섬 접근 끊기](world.md#ws-session)에 있습니다.

**초대 링크 응답** (없는 토큰, 만료·폐기된 링크는 모두 `410 INVITE_EXPIRED`)

- `POST /api/islands/{islandId}/invite-link` → `201`. 토큰은 256비트 무작위 값을 base64url로 적은 43자이고, 이 응답에서만 볼 수 있습니다. 프론트가 `https://<배포 주소>/invite/{token}`으로 링크를 만듭니다. 섬장만, 다른 섬에 속해 있으면 `409 INVITE_NOT_ALLOWED`.

  ```json
  { "token": "q1Zy…43자", "expiresAt": "2026-12-14T03:00:00Z" }
  ```
- `GET /api/islands/{islandId}/invites`의 `inviteLink`: 유효한 링크가 있으면 `{ "createdAt": "…", "expiresAt": "…" }`, 없으면 `null`. 토큰은 다시 보여 주지 않으므로 링크를 잃어버렸으면 새로 만듭니다.
- `DELETE /api/islands/{islandId}/invite-link` → `204` (링크가 없어도 `204`).
- `GET /api/invite-links/{token}` (IP당 1분에 20번, 넘으면 `429 TOO_MANY_REQUESTS`)

  ```json
  { "islandId": 12, "islandName": "하루의 섬", "ownerNickname": "하루", "memberCount": 2, "expiresAt": "2026-12-14T03:00:00Z" }
  ```
- `POST /api/invite-links/{token}/accept` → `200` `{ "islandId": 12, "name": "하루의 섬", "role": "MEMBER", "theme": null }`. 닉네임 초대 수락과 같은 순서로 검사하고, 이미 그 섬에 있는 사람(섬장 포함)이 수락하면 `409 INVITEE_UNAVAILABLE`입니다. 링크는 여러 사람이 쓸 수 있어서 수락해도 그대로 남습니다.
- 닉네임 초대든 링크든 다른 섬에 들어가면, 그 사람이 보낸 대기 중 초대는 취소되고 그 사람 섬의 링크는 폐기됩니다.

**다른 기능이 쓰는 `IslandFacade` 메서드**: `requireMember(islandId, userId)`(멤버가 아니거나 없는 섬이면 `403 NOT_ISLAND_MEMBER`), `isMember(islandId, userId)`(멤버인지 true/false. 멤버가 아닐 때 403이 아닌 다른 응답이 필요한 곳에서만 씀. 예: 다른 섬 메시지 신고는 `404 NOT_FOUND`), `isOwner(islandId, userId)`, `memberIds(islandId)`, `countIslandsOf(userId)`(지금 속한 섬 수, 0~2), `countIslands()`(전체 섬 수), `findOwnedIsland(userId)`(그 회원이 섬장인 내 섬의 `{name, memberCount}`. `memberCount`는 섬장을 뺀 섬원 수이고, 내 섬이 없으면 비어 있음. 탈퇴 경고 화면), `themeName(islandId)`(지금 적용한 테마 이름, 기본 테마면 `null`. 섬 입장 스냅샷), `deleteUserData(userId)`(탈퇴 때, 탈퇴 트랜잭션 안에서).
