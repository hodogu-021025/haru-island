# 회원가입 · 로그인 (auth)

> **담당: 팀장** · 로그인 기능의 설계는 팀장이 관리하고, 이 문서에는 **다른 기능과 프론트가 알아야 할 것**만 적습니다. 회원 테이블과 가입 이벤트는 [users.md](users.md), 에러 코드 전체는 [errors.md](errors.md#errors)에 있습니다.
>
> 지금은 회원가입, 닉네임 중복 확인, 로그인까지 들어와 있습니다. Access Token 확인(로그인 필터)과 `GET /api/me`는 다음 PR, 재발급과 로그아웃은 그다음 PR에서 만듭니다. "(다음 PR)"이라고 적힌 것은 아직 코드에 없습니다.

## API

| 메서드 | 경로 | 인증 | 하는 일 | 상태 |
|---|---|---|---|---|
| POST | `/api/auth/signup` | 불필요 | 회원가입 | 있음 |
| GET | `/api/auth/check-nickname?nickname=` | 불필요 | 닉네임 중복 확인 | 있음 |
| POST | `/api/auth/login` | 불필요 | 로그인, 토큰 발급 | 있음 |
| GET | `/api/me` | Access Token | 내 정보 (회원 번호, 이메일, 닉네임, 권한, 비밀번호 유무) | 다음 PR |
| POST | `/api/auth/refresh` | Refresh 쿠키 | Access Token 재발급 | 그다음 PR |
| POST | `/api/auth/logout` | Refresh 쿠키 | 로그아웃 | 그다음 PR |

로그인 없이 부를 수 있는 API(가입, 닉네임 확인, 로그인)는 **IP당 1분에 20회**까지입니다. 넘으면 `429 TOO_MANY_REQUESTS`이고, 입력값이 틀린 요청도 횟수에 들어갑니다 ([rate-limit.md](rate-limit.md)).

<a id="signup"></a>
### 회원가입

```http
POST /api/auth/signup
Content-Type: application/json

{ "email": "minsu@example.com", "password": "password1!", "nickname": "하루섬" }
```

```http
201 Created

{ "id": 42, "nickname": "하루섬" }
```

| 입력 | 규칙 | 틀리면 |
|---|---|---|
| `email` | 이메일 형식, 254자 이하, **영문·숫자·기호만**(ASCII). 앞뒤 공백은 지우고 소문자로 저장 | `400 INVALID_INPUT` |
| `password` | 8~64자, **UTF-8로 72바이트 이하** (한글은 한 글자에 3바이트라 24자까지) | `400 INVALID_INPUT` |
| `nickname` | 2~12자, **완성형 한글·영문·숫자만** (공백, 특수문자, 이모지, 자모만 있는 글자 불가). 앞뒤 공백은 지움 | `400 INVALID_INPUT` |

- 가입은 토큰을 주지 않습니다. 프론트는 가입에 성공하면 이어서 로그인 API를 부릅니다.
- 이메일은 대소문자를 구분하지 않습니다 (`Minsu@Example.com`으로 가입하면 `minsu@example.com`으로 로그인). 닉네임도 대소문자만 다르면 같은 닉네임으로 봅니다. 화면에는 입력한 모양 그대로 보입니다.
- 가입하면 같은 트랜잭션에서 내 섬과 지갑이 생깁니다 ([users.md의 가입 이벤트](users.md#signup-event)). 이 중 하나라도 실패하면 가입도 취소되고 `500 INTERNAL_ERROR`입니다.
- 금칙어 검사는 채팅의 금칙어 기능이 생기면 붙입니다.

<a id="check-nickname"></a>
### 닉네임 중복 확인

```http
GET /api/auth/check-nickname?nickname=하루섬

200 OK
{ "available": true }
```

- 형식이 틀린 닉네임은 `400 INVALID_INPUT`입니다 (`fieldErrors[0].field`가 `nickname`). 가입과 같은 규칙입니다.
- 입력하는 동안 보여 주는 안내용입니다. 확인한 뒤 가입하기 전에 다른 사람이 먼저 가져갈 수 있으므로, 가입 API가 다시 확인해서 `409 DUPLICATE_NICKNAME`을 줄 수 있습니다.
- 이메일 중복 확인 API는 없습니다. 가입 여부를 알아내는 통로가 하나 더 생기기 때문입니다. 이메일 중복은 가입할 때 `409 DUPLICATE_EMAIL`로 알려 줍니다.

<a id="login"></a>
### 로그인

```http
POST /api/auth/login
Content-Type: application/json

{ "email": "minsu@example.com", "password": "password1!" }
```

```http
200 OK
Set-Cookie: refresh_token=<Refresh Token>; Path=/api/auth; Max-Age=1209600; Secure; HttpOnly; SameSite=Lax

{ "accessToken": "<Access Token>", "accessTokenExpiresAt": "2026-12-04T03:30:00Z" }
```

- 입력값은 **비어 있는지와 길이만** 봅니다 (이메일 254자, 비밀번호 72자 이하: 가입할 수 있는 값은 모두 통과하는 넉넉한 상한). 형식이 틀린 이메일이나 짧은 비밀번호는 400이 아니라 `401 LOGIN_FAILED`입니다.
- 이메일은 대소문자와 앞뒤 공백을 구분하지 않습니다.
- 없는 이메일과 틀린 비밀번호는 **같은 응답**(`401 LOGIN_FAILED`, 문구 "이메일 또는 비밀번호가 올바르지 않습니다")입니다. 프론트도 둘을 구분해서 안내하지 않습니다.
- **같은 이메일과 IP로 5번 틀리면 15분 동안** `429 TOO_MANY_REQUESTS`입니다. 이 동안에는 맞는 비밀번호도 429입니다. 로그인에 성공하면 횟수가 0으로 돌아갑니다.
- 정지된 계정은 비밀번호가 맞을 때만 `403 ACCOUNT_SUSPENDED`를 받습니다. 문구에 정지 기한이 들어 있습니다 (예: "이용이 정지된 계정입니다 (2026년 12월 11일 09:00까지)", 기한 없는 정지는 괄호 없음). 정지 기한이 지난 뒤 로그인하면 정지가 풀립니다.
- 로그인하면 **다른 기기의 로그인은 무효**가 됩니다 (동시 로그인 불가). 먼저 로그인한 기기는 다음 재발급 때 로그인 화면으로 갑니다.
- `Authorization` 헤더에 만료된 토큰이 붙어 있어도 로그인·가입·닉네임 확인은 막히지 않습니다.
- Redis에 문제가 있는 동안 **로그인은 `500 INTERNAL_ERROR`**입니다. Refresh Token을 저장하지 못하면 로그인을 성공시키지 않습니다.

### 에러와 프론트 동작

에러 응답 형식은 [CONVENTIONS.md의 에러 응답 형식](../CONVENTIONS.md#error-format)과 같습니다. 입력값 오류는 `fieldErrors`에 입력칸 이름과 문구가 들어 있으니, 문구를 그대로 그 입력칸 아래에 보여 주면 됩니다.

| 상태 | code | 상황 | 프론트 동작 |
|---|---|---|---|
| 400 | `INVALID_INPUT` | 입력 규칙 위반 | `fieldErrors[].field` 입력칸에 `message` 표시 |
| 409 | `DUPLICATE_EMAIL` | 이미 가입된 이메일 | 이메일 입력칸에 표시 |
| 409 | `DUPLICATE_NICKNAME` | 이미 쓰는 닉네임 (대소문자 무시) | 닉네임 입력칸에 표시 |
| 401 | `LOGIN_FAILED` | 이메일 또는 비밀번호가 틀림 | 로그인 폼에 `message` 표시 |
| 403 | `ACCOUNT_SUSPENDED` | 정지된 계정의 로그인 | `message`(정지 기한 포함) 안내 + 로그인 화면. 재발급하지 않음 |
| 429 | `TOO_MANY_REQUESTS` | IP 호출 한도 초과, 로그인 5번 실패 | "잠시 후 다시 시도해 주세요" |
| 500 | `INTERNAL_ERROR` | 서버 오류 (가입 이벤트 리스너 실패 포함) | "잠시 후 다시 시도해 주세요" |

토큰 쪽 코드(`ACCESS_TOKEN_EXPIRED` 등)와 무한 재발급을 막는 규칙은 [errors.md의 인증 쪽 에러 코드](errors.md)에 있습니다. **401 중에 재발급을 시도하는 것은 `ACCESS_TOKEN_EXPIRED` 하나뿐**이고, 나머지 401은 바로 로그인 화면으로 보냅니다.

<a id="auth-user"></a>
## 내 기능에서 로그인한 사용자 쓰기

로그인 필터는 다음 PR에서 들어오지만, **컨트롤러와 테스트는 지금 아래처럼 만들어 두면** 필터가 들어온 뒤에도 고칠 것이 없습니다.

```java
@GetMapping("/api/islands/{islandId}/schedules")
List<ScheduleResponse> list(@AuthenticationPrincipal AuthUser user, @PathVariable Long islandId) {
    return scheduleService.list(user.userId(), islandId);
}
```

- **내 userId는 항상 `AuthUser`에서 꺼냅니다.** 요청 본문·경로·쿼리로 받지 않습니다. 사용자가 고칠 수 있는 값을 믿으면 남의 계정으로 행동할 수 있습니다.
- `AuthUser`에는 `userId`와 `role`(`USER` / `ADMIN`)만 있습니다. 닉네임 등이 필요하면 DB에서 읽습니다. 토큰을 발급한 뒤 바뀌었을 수 있기 때문입니다.
- 테스트에서는 `@WithAuthUser`를 붙입니다. Spring의 `@WithMockUser`는 `AuthUser`를 넣지 않아서 `user`가 `null`이 됩니다.
  ```java
  @Test
  @WithAuthUser(userId = 7)
  void listsMySchedules() throws Exception { ... }

  @Test
  @WithAuthUser(userId = 1, role = Role.ADMIN)
  void adminOnly() throws Exception { ... }
  ```
- `/api/admin/**`는 `ADMIN`만 부를 수 있고, 그 밖의 새 API는 따로 설정하지 않아도 로그인이 필요합니다 ([security.md](security.md)).

## 토큰

| | Access Token | Refresh Token |
|---|---|---|
| 보관 | **프론트 메모리** (변수·상태). `localStorage`·`sessionStorage`·쿠키에 넣지 않음 | `refresh_token` 쿠키 (`HttpOnly`, `Path=/api/auth`). JS에서 읽을 수 없음 |
| 보내는 법 | `Authorization: Bearer <토큰>` | 브라우저가 재발급·로그아웃 요청에 자동으로 실음 |
| 기간 | 30분. 만료 1~2분 전에 미리 재발급 | 마지막으로 쓴 날부터 14일 (재발급할 때마다 연장) |

- 로그인 응답의 `accessTokenExpiresAt`은 UTC(`Z`)이고 토큰 안의 만료 시각과 같습니다. 프론트는 이 값으로 미리 재발급할 때를 정합니다.
- 새로고침하면 메모리의 Access Token이 사라지므로, 앱이 처음 뜰 때 재발급을 한 번 불러 로그인 상태를 되살립니다 (그다음 PR).
- Access Token에는 회원 번호, 권한, 로그인을 구분하는 ID만 들어 있고 닉네임·이메일은 없습니다. 프론트는 토큰을 풀어서 쓰지 않고, 내 정보는 `GET /api/me`(다음 PR)로 받습니다.
- 서버는 토큰을 `HS256`으로 서명합니다. 키는 환경변수 `JWT_SECRET`(32바이트 이상)이고, 없거나 짧으면 서버가 뜨지 않습니다.

<a id="redis-keys"></a>
## 다른 기능이 쓰는 Redis 키 (다음 PR)

로그인 필터가 요청마다 두 키를 읽어 정지와 강제 로그아웃을 바로 반영합니다. **관리자 정지·권한 회수처럼 이 키를 쓰는 기능은 아래 형식을 그대로 따릅니다.**

| 키 | 값 | TTL | 필터 동작 |
|---|---|---|---|
| `suspended:{userId}` | 정지 기한, UTC ISO-8601 (예: `2026-12-11T00:00:00Z`) | 정지 기간 | 있으면 `403 ACCOUNT_SUSPENDED` (문구의 "~까지"에 이 값을 씀) |
| `token-revoked-before:{userId}` | epoch **초** (예: `1796342400`) | 30분 (Access Token 최대 수명) | 토큰의 발급 시각(`iat`, 초)이 이 값 **이하**면 `401 ACCESS_TOKEN_INVALID` |

- Redis에 문제가 생겨 두 키를 읽지 못하면 필터는 토큰 서명만 확인하고 통과시킵니다 (WARN 로그). 호출 횟수 제한과 같은 방향입니다.
- 정지는 DB(`users.status`, `suspended_until`)에도 기록합니다. 키는 이미 발급된 토큰을 바로 막기 위한 것이고, 로그인할 때는 DB를 봅니다.
