# 회원가입 · 로그인 (auth)

> **담당: 팀장** · 로그인 기능의 설계는 팀장이 관리하고, 이 문서에는 **다른 기능과 프론트가 알아야 할 것**만 적습니다. 회원 테이블과 가입 이벤트는 [users.md](users.md), 에러 코드 전체는 [errors.md](errors.md#errors)에 있습니다.
>
> 지금은 회원가입, 닉네임 중복 확인, 로그인, 구글 로그인·구글 가입, Access Token 확인, `GET /api/me`, 아바타 캐릭터·펫 바꾸기, 재발급, 로그아웃, 섬 화면의 [실시간 연결](#realtime), 관리자 기능이 쓰는 [정지·해제 입구](#suspension), 비밀번호가 있는 회원의 [회원 탈퇴](#withdrawal)까지 들어와 있습니다. 구글 계정 연결·해제(설정)와 구글로만 가입한 회원의 탈퇴 본인 확인은 아직 없습니다.

## API

| 메서드 | 경로 | 인증 | 하는 일 | 상태 |
|---|---|---|---|---|
| POST | `/api/auth/signup` | 불필요 | 회원가입 | 있음 |
| GET | `/api/auth/check-nickname?nickname=` | 불필요 | 닉네임 중복 확인 | 있음 |
| POST | `/api/auth/login` | 불필요 | 로그인, 토큰 발급 | 있음 |
| GET | `/oauth2/authorization/google` | 불필요 | 구글 로그인 시작 (페이지 이동, [아래](#google-login)) | 있음 |
| GET | `/login/oauth2/code/google` | 불필요 | 구글에서 돌아오는 주소 (페이지 이동) | 있음 |
| POST | `/api/auth/oauth/signup` | 가입 티켓 쿠키 | 구글 첫 로그인 뒤 닉네임으로 가입, 토큰 발급 ([아래](#google-signup)) | 있음 |
| GET | `/api/me` | Access Token | 내 정보 (회원 번호, 이메일, 닉네임, 권한, 비밀번호 유무, 구글 연결 여부, 아바타) | 있음 |
| PUT | `/api/me/avatar` | Access Token | 3D 섬의 내 아바타 캐릭터·펫 바꾸기 ([아래](#avatar)) | 있음 |
| GET | `/api/me/withdrawal-preview` | Access Token | 탈퇴하면 사라지는 것 (내 섬 이름, 섬원 수, 재화 잔액. [아래](#withdrawal)) | 있음 |
| POST | `/api/me/withdrawal` | Access Token | 회원 탈퇴. 본문에 본인 확인용 비밀번호 ([아래](#withdrawal)) | 있음 |
| POST | `/api/auth/refresh` | Refresh 쿠키 | Access Token 재발급 ([아래](#refresh)) | 있음 |
| POST | `/api/auth/logout` | Refresh 쿠키 | 로그아웃 ([아래](#logout)) | 있음 |

로그인 없이 부를 수 있는 API(가입, 닉네임 확인, 로그인, 구글 가입)와 구글 로그인 시작은 **각각 IP당 1분에 20회**까지입니다 (다섯 곳을 따로 셉니다). 넘으면 `429 TOO_MANY_REQUESTS`이고(구글 로그인 시작은 페이지 이동이라 `/login?error=TOO_MANY_REQUESTS`), 입력값이 틀린 요청도 횟수에 들어갑니다 ([rate-limit.md](rate-limit.md)).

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
| `password` | 8~20자, **UTF-8로 72바이트 이하** (이모지는 한 글자에 4바이트라 18자까지) | `400 INVALID_INPUT` |
| `nickname` | 2~12자, **완성형 한글·영문·숫자만** (공백, 특수문자, 이모지, 자모만 있는 글자 불가), **금칙어가 들어 있지 않음**. 앞뒤 공백은 지움 | `400 INVALID_INPUT` |

- 가입은 토큰을 주지 않습니다. 프론트는 가입에 성공하면 이어서 로그인 API를 부릅니다.
- 이메일은 대소문자를 구분하지 않습니다 (`Minsu@Example.com`으로 가입하면 `minsu@example.com`으로 로그인). 닉네임도 대소문자만 다르면 같은 닉네임으로 봅니다. 화면에는 입력한 모양 그대로 보입니다.
- 가입하면 같은 트랜잭션에서 내 섬과 지갑이 생깁니다 ([users.md의 가입 이벤트](users.md#signup-event)). 이 중 하나라도 실패하면 가입도 취소되고 `500 INTERNAL_ERROR`입니다.
- 금칙어는 관리자가 등록한 목록([⑧ 관리자](admin.md#admin) "금칙어")으로 확인합니다. 채팅과 같이 대소문자를 구분하지 않고, 낱말 안에 끼어 있어도 걸립니다 (`ChatFacade.containsBannedWord`). 채팅은 가려서 보여 주지만 닉네임은 가릴 수 없어 받지 않습니다. 형식 오류와 같이 `fieldErrors[0].field`가 `nickname`이고 문구는 "닉네임에 쓸 수 없는 말이 들어 있습니다"입니다. 금칙어를 나중에 등록해도 이미 가입한 회원의 닉네임은 그대로 둡니다 (닉네임 변경 기능은 범위 밖).

<a id="check-nickname"></a>
### 닉네임 중복 확인

```http
GET /api/auth/check-nickname?nickname=하루섬

200 OK
{ "available": true }
```

- 형식이 틀리거나 금칙어가 든 닉네임은 `400 INVALID_INPUT`입니다 (`fieldErrors[0].field`가 `nickname`). 가입과 같은 규칙입니다.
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
- **같은 이메일과 IP로 5번 틀리면 15분 동안** `429 TOO_MANY_REQUESTS`입니다. 동시에 여러 번 보내도 비밀번호는 5번 넘게 비교하지 않습니다 (5번이 끝나기 전에 온 나머지는 429). 이 동안에는 맞는 비밀번호도 429입니다. 로그인에 성공하면 횟수가 0으로 돌아갑니다.
- 정지된 계정은 비밀번호가 맞을 때만 `403 ACCOUNT_SUSPENDED`를 받습니다. 문구에 정지 기한이 들어 있습니다 (예: "이용이 정지된 계정입니다 (2026년 12월 11일 09:00까지)", 기한 없는 정지는 괄호 없음). 정지 기한이 지난 뒤 로그인하면 정지가 풀립니다.
- 로그인하면 **다른 기기의 로그인은 무효**가 됩니다 (동시 로그인 불가). 먼저 로그인한 기기는 다음 재발급 때 로그인 화면으로 갑니다. 먼저 로그인한 기기의 실시간 연결을 바로 끊는 것(close 4004 `OTHER_DEVICE_LOGIN`)은 이메일·구글 로그인 모두 아직 하지 않습니다 (끊는 방식을 정한 뒤 함께 붙임).
- `Authorization` 헤더에 만료된 토큰이 붙어 있어도 로그인·가입·닉네임 확인은 막히지 않습니다.
- Redis에 문제가 있는 동안 **로그인은 `500 INTERNAL_ERROR`**입니다. Refresh Token을 저장하지 못하면 로그인을 성공시키지 않습니다.

<a id="google-login"></a>
### 구글 로그인

브라우저가 페이지를 이동하는 방식이라 API 호출이 아닙니다. 경로는 Spring 기본값이고, 로컬은 Vite proxy, 배포는 CloudFront가 `/oauth2/*`·`/login/oauth2/*`를 백엔드로 넘깁니다.

```
프론트 "Google 계정으로 로그인" ── 페이지 이동 ──▶ GET /oauth2/authorization/google
   ├─ 서버: 인가 요청(state 등)을 Redis에 두고 쿠키에는 ID만 → 구글 로그인 화면으로
   └─ 같은 IP가 1분에 20번 넘게 시작 ──▶ /login?error=TOO_MANY_REQUESTS (인가 요청을 두지 않음)

구글 로그인·동의 ──▶ GET /login/oauth2/code/google?code=...&state=...
   ├─ 인가 요청 없음·만료(3분)·state 다름·동의 취소·Redis 문제 ──▶ /login?error=OAUTH_FAILED
   ├─ 연결된 회원, 정지 중 ──────────────────────────▶ /login?error=ACCOUNT_SUSPENDED
   ├─ 연결된 회원 ──▶ 로그인 처리 + Refresh 쿠키 ─────▶ /oauth/callback (프론트가 재발급으로 Access Token을 받음)
   └─ 처음 온 구글 계정 ──▶ 가입 티켓 + 티켓 쿠키 ────▶ /oauth/nickname (아래 구글 가입)
                            (이 브라우저에 남은 Refresh 쿠키는 지움)
```

- 구글 사용자는 **구글의 고유 ID(`sub`)로만** 찾습니다. 같은 이메일의 자체 가입 회원이 있어도 **자동으로 합치지 않고** 새 가입으로 갑니다. 이메일 인증이 없어서, 남의 이메일로 먼저 가입한 사람이 그 사람의 구글 계정을 가로챌 수 있기 때문입니다.
- 구글에 요청하는 범위는 `openid`, `profile`, `email`뿐입니다. 구글 계정 이메일은 화면 표시용으로만 저장합니다.
- **토큰을 주소에 붙이지 않습니다.** Refresh Token은 쿠키로만 주고, Access Token은 프론트가 `/oauth/callback`에서 [재발급](#refresh)으로 받습니다.
- 리다이렉트는 프론트 주소(`app.front-base-url`)를 앞에 붙인 절대 주소입니다. 리디렉션 URI도 `app.front-base-url` + `/login/oauth2/code/google`로 고정합니다 (로컬 `http://localhost:5173/login/oauth2/code/google`). 구글 콘솔에 등록한 값과 글자까지 같아야 합니다.
- 에러는 JSON이 아니라 프론트 주소의 쿼리(`?error=코드`)로 갑니다. 쿼리에는 코드만 있어서, 구글 로그인의 정지 안내에는 기한이 없습니다.
- 처음 온 구글 계정이면 이 브라우저에 남아 있던 Refresh 쿠키를 지웁니다. 다른 계정으로 로그인하려는 것이고, 남겨 두면 닉네임 화면이 이전 회원으로 로그인된 것으로 보고 섬으로 넘어가 버립니다.
- 콜백이 인가 요청을 꺼내기 전에 실패해도(`state` 없음 등) 실패 처리에서 쿠키와 Redis의 인가 요청을 지웁니다.
- 시작은 IP마다 1분에 20번까지입니다. 인가 요청은 3분 동안 Redis에 남아서, 막지 않으면 로그인 없이 시작만 계속 불러 Redis를 채울 수 있습니다 (운영 Redis는 꽉 차도 키를 지우지 않아 로그인·재발급이 모두 실패함).
- 프론트는 구글로 떠나기 전에 `?next=` 주소를 sessionStorage(`haru.oauthNext`, 이 탭에만)에 적어 두고, `/oauth/callback`이나 가입을 마친 뒤 그 주소로 갑니다. 실패해 로그인 화면으로 돌아와도 그 주소로 이어 갑니다. 꺼낼 때 이 앱 안의 경로인지 다시 확인합니다.
- 서버 세션을 만들지 않습니다(`JSESSIONID` 없음). 구글 키(`GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`)가 없는 서버도 뜨고, 그때 구글 로그인은 `/login?error=OAUTH_FAILED`로 돌아갑니다.

구글 로그인 동안만 쓰는 쿠키입니다. 모두 `HttpOnly`, `Secure`, `SameSite=Lax`이고(구글에서 돌아오는 이동에도 실려야 해서 `Strict`가 아님), 쿠키에는 추측할 수 없는 ID만 넣고 내용은 Redis에 둡니다.

| 쿠키 | 담는 것 | `Path` | 수명 (Redis 키) |
|---|---|---|---|
| `oauth2_auth_request` | 인가 요청 ID. 돌아오면 Redis에서 꺼내면서 지워 한 번만 쓰임 | `/` | 3분 (`oauth2-auth-request:{ID}`) |
| `oauth_signup` | 가입 티켓 ID (구글 `sub`·이메일) | `/api/auth/oauth` | 10분 (`oauth-signup:{ID}`) |

<a id="google-signup"></a>
### 구글 가입

구글 첫 로그인이면 회원을 만들지 않고 `/oauth/nickname`에서 닉네임을 받습니다. 닉네임 없는 회원이 생기지 않게 하려는 것입니다.

```http
POST /api/auth/oauth/signup
Origin: https://<배포 주소>
Cookie: oauth_signup=<가입 티켓 ID>
Content-Type: application/json

{ "nickname": "하루섬" }
```

```http
201 Created
Set-Cookie: refresh_token=<Refresh Token>; Path=/api/auth; Max-Age=1209600; Secure; HttpOnly; SameSite=Lax
Set-Cookie: oauth_signup=; Path=/api/auth/oauth; Max-Age=0; Secure; HttpOnly; SameSite=Lax

{ "accessToken": "<Access Token>", "accessTokenExpiresAt": "2026-12-08T03:30:00Z" }
```

- 가입하면 바로 로그인됩니다. 응답은 로그인과 같은 모양이고, 가입 티켓은 지웁니다.
- 닉네임 규칙은 [회원가입](#signup)과 같습니다 (`400 INVALID_INPUT`, `409 DUPLICATE_NICKNAME`). 이때 **티켓은 그대로**라 다른 닉네임으로 다시 보내면 됩니다. 입력값 오류는 Origin·티켓 확인보다 먼저 답합니다.
- 티켓 쿠키가 없거나 만료(10분)됐으면 `401 OAUTH_SIGNUP_EXPIRED`이고, 쓸 수 없는 티켓 쿠키도 지웁니다. 프론트는 로그인 화면에서 구글 로그인부터 다시 하게 합니다.
- 회원(이메일·비밀번호 없음), 구글 계정 연결, 내 섬·지갑([가입 이벤트](users.md#signup-event))을 한 트랜잭션에서 만듭니다.
- 같은 구글 계정으로 **이미 가입돼 있으면 새로 만들지 않고 그 회원으로 로그인**시킵니다. 보낸 닉네임은 쓰지 않습니다. 동시에 들어온 가입(두 탭에서 거의 같이 보냄)은 DB의 unique 제약이 마지막에 막고, 나중 요청은 먼저 가입된 회원으로 로그인합니다. 회원은 만들었는데 로그인 처리(Redis)가 실패한 경우에도 티켓이 남아 있어서, 같은 티켓으로 다시 보내면 그 회원으로 로그인합니다.
- 가입과 로그인이 끝나면 티켓을 지웁니다. 그래서 **성공 응답을 받지 못하고 다시 보내거나, 다른 탭에서 나중에 보내면 `401 OAUTH_SIGNUP_EXPIRED`**입니다. 이때는 구글 로그인을 다시 하면 이미 가입된 회원으로 바로 로그인됩니다.
- 이미 연결된 회원이 정지 중이면 `403 ACCOUNT_SUSPENDED`(정지 기한 문구 포함)이고 티켓은 남습니다. 프론트는 그 문구를 로그인 화면에 안내합니다. Redis 문제로 로그인 처리를 못 하면 `500 INTERNAL_ERROR`이고 티켓은 남습니다.
- `Origin` 확인은 [재발급](#refresh)과 같습니다 (`403 INVALID_ORIGIN`).
- 닉네임 화면은 **항상** "이미 이메일로 가입했다면, 이메일로 로그인한 뒤 설정에서 구글 계정을 연결하세요"를 보여 줍니다. 같은 이메일의 계정이 있을 때만 보여 주면 가입 여부가 드러납니다.

<a id="refresh"></a>
### 재발급

```http
POST /api/auth/refresh
Origin: https://<배포 주소>
Cookie: refresh_token=<Refresh Token>
```

```http
200 OK
Set-Cookie: refresh_token=<새 Refresh Token>; Path=/api/auth; Max-Age=1209600; Secure; HttpOnly; SameSite=Lax

{ "accessToken": "<새 Access Token>", "accessTokenExpiresAt": "2026-12-08T03:58:00Z" }
```

- 본문 없이 보냅니다. 브라우저가 쿠키를 자동으로 싣습니다 (`Path=/api/auth`). 응답 모양은 로그인과 같습니다.
- **재발급할 때마다 Refresh Token도 바뀝니다** (Rotation). 새 쿠키의 수명은 다시 14일이라, 마지막으로 쓴 날부터 14일 동안 로그인이 유지됩니다.
- 새 Access Token의 권한은 DB에서 다시 읽습니다. 그사이 관리자 권한이 생기거나 회수됐으면 새 토큰에 반영됩니다.
- **여러 탭이 거의 동시에 재발급해도 됩니다.** 먼저 온 요청이 토큰을 바꾸고, 10초 안에 직전 토큰으로 온 요청은 토큰을 다시 바꾸지 않고 **지금 유효한 토큰으로 쿠키를 다시** 받습니다. 바꾼 응답을 받지 못하고(새로고침, 시간 초과) 다시 보낸 경우도 같아서, 브라우저가 예전 토큰을 계속 들고 있다가 다음 재발급에서 재사용으로 몰리지 않습니다.
- **이미 바뀐 예전 토큰이 10초 뒤에 다시 쓰이면 탈취로 봅니다**: `401 REFRESH_TOKEN_REUSED`이고, 로그인 기록을 지우고 실시간 연결을 끊습니다(close 4005 `LOGGED_OUT`). 진짜 사용자의 새 토큰도 함께 무효가 되므로 다시 로그인해야 합니다.
- 그 밖의 401은 `REFRESH_TOKEN_INVALID`입니다: 쿠키 없음, 서명·형식이 틀림, 만료, 로그아웃함, **다른 기기에서 새로 로그인함**(밀려난 기기), 탈퇴함. 401이면 응답이 쿠키도 지웁니다.
- 정지된 계정은 `403 ACCOUNT_SUSPENDED`이고 토큰을 바꾸지 않습니다 (쿠키도 그대로). 정지 기한이 지난 뒤 재발급하면 정지가 풀립니다.
- `Origin` 헤더가 없으면 `403 INVALID_ORIGIN`, 허용 목록(`app.allowed-origins`) 밖이면 CORS가 403으로 막습니다. 쿠키로 인증하는 API를 다른 사이트가 부르지 못하게 하는 것입니다 (브라우저는 POST에 항상 `Origin`을 실음).
- **`/api/auth/refresh`가 401이면 절대 다시 재발급하지 않고** 로그인 화면으로 갑니다 ([에러 코드](errors.md)).

<a id="logout"></a>
### 로그아웃

```http
POST /api/auth/logout
Origin: https://<배포 주소>
Cookie: refresh_token=<Refresh Token>
```

```http
200 OK
Set-Cookie: refresh_token=; Path=/api/auth; Max-Age=0; Secure; HttpOnly; SameSite=Lax
```

- **항상 200**이고 쿠키를 지웁니다. 쿠키가 없거나 만료돼도 로그아웃할 수 있어야 하기 때문입니다. 프론트는 메모리의 Access Token도 버립니다.
- 쿠키의 토큰이 **지금 로그인의 것일 때만** 로그인 기록을 지우고 실시간 연결을 끊습니다(close 4005). 다른 기기에서 새로 로그인해 밀려난 기기에서 로그아웃하면 새 기기의 로그인은 그대로입니다.
- Access Token은 서버에 저장하지 않으므로 로그아웃한 뒤에도 만료(최대 30분)까지는 유효합니다. 정지·탈퇴처럼 바로 막아야 할 때는 [Redis 키](#redis-keys)로 막습니다.
- `Origin` 확인은 재발급과 같습니다.

<a id="me"></a>
### 내 정보

```http
GET /api/me
Authorization: Bearer <Access Token>

200 OK
{ "id": 42, "email": "minsu@example.com", "nickname": "하루섬", "role": "USER", "hasPassword": true,
  "googleConnected": false, "avatar": { "character": "character-male-a", "pet": null } }
```

- `email`은 구글로만 가입한 회원이면 `null`입니다. `hasPassword`가 `false`면 이메일·비밀번호 로그인을 쓸 수 없는 회원입니다.
- `role`은 `USER` 또는 `ADMIN`이고, 토큰이 아니라 DB의 값입니다.
- `googleConnected`는 구글 계정이 연결돼 있는지입니다 (구글로 가입했거나, 나중에 설정에서 연결함).
- 프론트는 로그인 직후와 새로고침 뒤에 이 API로 내 정보를 채웁니다.
- `avatar`는 아래 [아바타 캐릭터·펫](#avatar)입니다.

<a id="my-info-window"></a>
**내 정보 창**: 섬 화면 오른쪽 위 [메뉴]의 **[내 정보]**를 누르면 가운데에 뜹니다. 창의 모양은 [메뉴]에서 여는 다른 창과 같습니다 ([world.md](world.md)의 "메뉴에서 여는 창").

- 내 캐릭터 얼굴, 닉네임, 이메일(`null`이면 줄을 뺌), 로그인 방법(이메일, 구글)을 보여 줍니다.
- **[로그아웃]**과 **[회원 탈퇴]**가 여기에 있습니다. 내 정보를 받지 못했어도 로그아웃은 할 수 있습니다.
- [회원 탈퇴]를 누르면 `withdrawal-preview`로 받은 사라지는 것을 먼저 보여 주고 비밀번호를 받습니다 ([회원 탈퇴](#withdrawal)). 관리자 계정과 구글로만 가입한 회원에게는 버튼 대신 탈퇴할 수 없는 까닭을 보여 줍니다.

<a id="avatar"></a>
### 아바타 캐릭터·펫

3D 섬에서 보이는 내 아바타의 캐릭터 모델과, 아바타를 따라다니는 펫입니다. 다른 섬원에게도 보입니다 (섬 입장 스냅샷·`JOIN`에 넣고, 섬에 있는 동안 바꾸면 `LOOK`으로 알립니다. 형식은 [world.md](world.md#presence)).

```http
PUT /api/me/avatar
Authorization: Bearer <Access Token>
{ "character": "character-robot", "pet": "animal-dog" }

200 OK
{ "character": "character-robot", "pet": "animal-dog" }
```

- 두 값을 모두 덮어씁니다. `character`는 필수, `pet`은 펫을 두지 않으려면 `null`입니다 (빈 문자열 `""`은 목록에 없는 이름으로 보고 400).
- 고를 수 있는 이름은 프론트의 3D 모델 목록과 같습니다: 캐릭터 20종(`character-male-a` ~ `character-zombie`, Kenney Mini Characters), 펫 24종(`animal-beaver` ~ `animal-tiger`, Kenney Cube Pets). 서버의 목록은 `auth.domain.AvatarCatalog`, 프론트는 `features/world/assets.ts`이고 모델을 늘리면 둘을 함께 고치고 뽑기 아이템도 넣습니다.
- **가진 것만 쓸 수 있습니다.** 남자 A(`character-male-a`), 여자 A(`character-female-a`), 펫 없음은 누구나 쓰고, 나머지는 상점에서 [뽑아야](shop.md#draw) 씁니다. 갖지 않은 것으로 바꾸면 `403 AVATAR_NOT_OWNED`이고 아무것도 바뀌지 않습니다. 지금 쓰고 있는 값을 그대로 보낸 쪽은 확인하지 않습니다.
- 목록에 없는 이름이나 빠진 캐릭터는 `400 INVALID_INPUT`이고 `fieldErrors[].field`가 `character` 또는 `pet`입니다.
- 고른 적이 없는 회원은 `character-male-a`, 펫 없음입니다.
- 화면: 섬 화면 오른쪽 위 [메뉴]의 **[캐릭터]**를 누르면 [캐릭터]·[펫] 탭이 있는 창이 뜹니다. 고르면 바로 바뀌고, 바뀐 모습을 보며 더 고를 수 있게 창은 닫히지 않습니다 (`world/AvatarPicker`). 뽑지 않은 것은 자물쇠와 함께 목록 뒤쪽에 보이고, 누르면 상점의 뽑기 탭이 열립니다.
- 실제로 바뀌면 `AvatarChangedEvent(userId, character, pet)`를 발행합니다 (같은 값이면 발행하지 않음). 받는 기능은 [커밋 뒤에](../CONVENTIONS.md#after-commit) 처리합니다. 다른 기능이 섬 입장 때 읽을 때는 `AuthFacade.findAvatar(userId)`를 씁니다.
- 상점의 "아바타 꾸미기" 아이템(산 것을 착용)은 이것과 따로, 상점 설계 때 정합니다.

<a id="withdrawal"></a>
### 회원 탈퇴

탈퇴하면 **내 섬도 함께 삭제**됩니다. 섬은 관리자도 지우지 않고 이때만 사라지므로, 프론트는 탈퇴 전에 무엇이 사라지는지 실제 값으로 보여 주고 확인을 받습니다.

```http
GET /api/me/withdrawal-preview
Authorization: Bearer <Access Token>

200 OK
{ "islandName": "하루섬의 섬", "islandMemberCount": 2, "balance": 120 }
```

- `islandMemberCount`는 내 섬에서 나가게 되는 섬원 수입니다 (나는 빼고 셈). `islandName`은 내 섬이 없으면 `null`입니다.

```http
POST /api/me/withdrawal
Authorization: Bearer <Access Token>
Origin: https://<프론트 주소>
{ "password": "password1!" }

204 No Content
Set-Cookie: refresh_token=; Max-Age=0; ...
```

- **본인 확인**: 비밀번호를 다시 받습니다. 비어 있거나 틀리면 `400 REAUTH_FAILED`입니다. 실패는 [로그인 실패](rate-limit.md)와 **같은 횟수(이메일 + IP)** 로 세서, 로그인과 합쳐 5번 틀리면 15분 동안 `429 TOO_MANY_REQUESTS`입니다 (맞는 비밀번호도, 로그인도).
- **구글로만 가입한 회원**(`hasPassword`가 `false`)은 비밀번호가 없어서 구글에 한 번 더 로그인해 확인합니다. 그 확인은 아직 없어서 지금은 `400 REAUTH_FAILED`("구글 계정으로 본인 확인이 필요합니다")입니다.
- **관리자 계정**은 `409 ADMIN_WITHDRAWAL_FORBIDDEN`입니다. 권한을 먼저 회수한 뒤 탈퇴합니다.
- **정지된 계정**은 로그인할 수 없어서 탈퇴할 수 없습니다 (`403 ACCOUNT_SUSPENDED`). 정지를 피해 탈퇴하고 다시 가입하는 것을 막습니다.
- 다른 사이트가 대신 보낸 요청을 막으려고 `Origin`을 확인합니다 (`403 INVALID_ORIGIN`, [재발급](#refresh)과 같은 검사).
- 성공하면 프론트는 메모리의 Access Token을 버리고 로그인 화면으로 가서 "탈퇴했어요"를 보여 줍니다. 서버는 응답을 보내기 전에 실시간 연결을 끊을 수 있어서(4005), 프론트는 탈퇴 요청을 보내는 동안 재발급을 막습니다. 막지 않으면 재발급이 401을 받아 "로그인이 끝났어요"로 안내됩니다. 탈퇴 요청의 답을 받지 못하면(끊김·시간 초과·5xx) 재발급으로 확인합니다. 토큰을 받으면 로그인을 그대로 두고 다시 누르게 합니다. 401이면 로그인 화면으로 가서 "로그인이 끝났어요. 탈퇴가 처리됐다면 이 계정으로 다시 로그인할 수 없어요"로 안내합니다. 401만으로는 탈퇴됐는지 다른 기기에서 로그인했는지 알 수 없어 "탈퇴했어요"라고 하지 않습니다.
- 탈퇴를 누른 뒤 보내기 직전의 재발급이 다른 계정의 토큰을 받아 오면(다른 탭에서 다른 계정으로 로그인함) 프론트는 탈퇴를 보내지 않습니다. 사라지는 것을 보여 준 계정이 아니기 때문입니다. 내 정보 화면으로 돌아가 "다른 탭에서 다른 계정으로 로그인해 탈퇴하지 않았어요"라고 알립니다.

**지우는 것과 남기는 것**

| | 탈퇴하면 |
|---|---|
| 회원 행 (`users`) | **지우지 않고 익명화**: `status = WITHDRAWN`, 이메일·비밀번호·닉네임을 비우고 `withdrawn_at`을 남김. 이 행을 가리키는 기록이 깨지지 않고, 화면에는 "탈퇴한 사용자"로 보임 ([users.md](users.md)) |
| 내 섬과 그 섬의 소속·초대·일정·여행·채팅 | 삭제. 섬원은 "혼자" 상태로 돌아감 ([island.md](island.md#island)) |
| 섬원으로 들어가 있던 섬 | 나가기와 같음. 그 섬에 남긴 일정·채팅은 "탈퇴한 사용자"로 남음 |
| 지갑, 보유 아이템 ([shop.md](shop.md)), 하루 기록 ([record.md](record.md)), 구글 계정 연결 | 삭제 |
| 결제, 재화 내역, 신고·경고, 문의, 관리자 조치 이력, AI 호출 기록 | 남김 (운영 기록. 회원 행이 익명이라 누구의 것인지는 알 수 없음) |

- 이메일·닉네임을 비우므로 **같은 이메일·닉네임·구글 계정으로 다시 가입할 수 있습니다.** 예전 기록은 새 계정과 이어지지 않습니다.

**처리 순서** (한 트랜잭션. 하나라도 실패하면 전부 롤백)

1. `ShopFacade.deleteUserData` → 2. `IslandFacade.deleteUserData` → 3. 회원을 읽어 다시 확인 → 4. `RecordFacade.deleteUserData` → 5. 구글 계정 연결 삭제 → 6. 회원 익명화 → `MemberWithdrawnEvent(userId)` 발행

- **부르는 순서가 잠금 순서입니다: 지갑 → 섬(id 순서) → 회원.** 구매·충전·재화 지급은 지갑을 잠근 뒤 그 회원을 가리키는 행을 넣는데, 이때 DB가 회원 행을 확인합니다. 탈퇴가 회원 행을 먼저 잠그고 지갑을 기다리면 둘이 서로를 기다리다 한쪽이 실패합니다. 탈퇴 때 지울 데이터가 있는 기능을 더할 때는 이 순서를 깨지 않는지 확인합니다.
- 본인 확인(비밀번호, 관리자 여부)은 트랜잭션 **밖에서** 하고, 회원은 잠금이 끝난 **3번에서 처음** 읽습니다. 먼저 읽어 두면 그사이 커밋된 정지·탈퇴를 보지 못합니다. 3번에서 이미 탈퇴한 회원이면(요청이 겹침) 아무것도 바꾸지 않고 204, 그사이 정지됐으면 롤백하고 403입니다.
- [커밋 뒤에](../CONVENTIONS.md#after-commit) 로그인 기능이 강제 로그아웃을 합니다: `token-revoked-before:{userId}` 기록([아래](#redis-keys)) → Refresh Token 삭제 → 접속 중이면 close 4005 `LOGGED_OUT`.
  - 이 처리는 같은 탈퇴에서 나온 **다른 이벤트의 처리보다 먼저** 실행합니다 (`WithdrawalListener`의 `@Order`). 섬 기능은 탈퇴하는 회원이 남의 섬에서 빠진 것도 `IslandMemberRemovedEvent`로 알리는데, 그쪽이 먼저 돌면 탈퇴한 회원의 연결이 토큰을 막기도 전에 4006으로 닫혀 프론트가 내 섬으로 다시 연결하려 듭니다.
  - 내 섬에 들어가 있던 **섬원**의 연결은 섬 기능이 낸 `IslandMemberRemovedEvent`를 실시간 기능이 정리합니다 (4006, [world.md](world.md)).
  - `token-revoked-before`의 값은 지금이 아니라 **Access Token 수명(30분) 뒤**로 쓰고 TTL은 그 두 배입니다. 탈퇴와 겹친 로그인·재발급은 커밋 전의 회원을 읽고 커밋 직후에 토큰을 발급할 수 있어서, 그 토큰까지 막습니다. 탈퇴한 회원 번호로는 다시 로그인할 일이 없어 막아도 되는 토큰뿐입니다.
- 한계: 탈퇴가 커밋되는 순간에 **이미 서버에 들어와 있던 본인의 다른 요청**(다른 탭)은 필터를 지난 뒤라 막히지 않습니다. 예를 들어 하루 기록 저장은 커밋 직후에 저장되어 익명화된 회원의 기록 한 건으로 남을 수 있습니다. 로그인 기능에서는 따로 막지 않고, 회원 행 잠금을 기다렸다가 이어지는 처리(초대 링크 수락 등)는 그 기능이 잠근 뒤 회원 상태를 다시 확인해야 합니다.

### 에러와 프론트 동작

에러 응답 형식은 [CONVENTIONS.md의 에러 응답 형식](../CONVENTIONS.md#error-format)과 같습니다. 입력값 오류는 `fieldErrors`에 입력칸 이름과 문구가 들어 있으니, 문구를 그대로 그 입력칸 아래에 보여 주면 됩니다.

| 상태 | code | 상황 | 프론트 동작 |
|---|---|---|---|
| 400 | `INVALID_INPUT` | 입력 규칙 위반 | `fieldErrors[].field` 입력칸에 `message` 표시 |
| 409 | `DUPLICATE_EMAIL` | 이미 가입된 이메일 | 이메일 입력칸에 표시 |
| 409 | `DUPLICATE_NICKNAME` | 이미 쓰는 닉네임 (대소문자 무시) | 닉네임 입력칸에 표시 |
| 401 | `LOGIN_FAILED` | 이메일 또는 비밀번호가 틀림 | 로그인 폼에 `message` 표시 |
| 401 | `OAUTH_SIGNUP_EXPIRED` | 구글 가입 티켓 없음·만료 | "다시 구글로 로그인해 주세요" + 로그인 화면 |
| (쿼리) | `OAUTH_FAILED` | 구글 동의 취소, 구글 쪽 오류, 인가 요청 없음·만료, 구글 키 없음, Redis 문제 | 로그인 화면에 "구글 로그인에 실패했어요" (`/login?error=OAUTH_FAILED`) |
| 400 | `REAUTH_FAILED` | 탈퇴 본인 확인 실패 (비밀번호가 비었거나 틀림, 구글로만 가입한 회원) | 비밀번호 입력칸에 `message` 표시 |
| 409 | `ADMIN_WITHDRAWAL_FORBIDDEN` | 관리자 계정이 탈퇴하려 함 | `message`("관리자 권한을 먼저 회수해야 합니다") 안내 |
| 401 | `ACCESS_TOKEN_EXPIRED` | Access Token 만료 | **재발급 후 원래 요청을 한 번 다시 시도** |
| 401 | `ACCESS_TOKEN_INVALID` | Access Token 없음, 서명·형식 오류, 강제 로그아웃 전에 발급된 토큰 | 로그인 화면 |
| 403 | `ACCOUNT_SUSPENDED` | 정지된 계정의 로그인·API 호출 | `message`(정지 기한 포함) 안내 + 로그인 화면. 재발급하지 않음 |
| 403 | `ACCESS_DENIED` | 관리자가 아닌 회원이 `/api/admin/**` 호출 | (정상 화면에서는 생기지 않음) |
| 429 | `TOO_MANY_REQUESTS` | IP 호출 한도 초과, 로그인·탈퇴 본인 확인 5번 실패 (구글 로그인 시작은 `/login?error=TOO_MANY_REQUESTS`) | "잠시 후 다시 시도해 주세요" |
| 500 | `INTERNAL_ERROR` | 서버 오류 (가입 이벤트 리스너 실패 포함) | "잠시 후 다시 시도해 주세요" |

재발급 쪽 코드(`REFRESH_TOKEN_INVALID` 등)와 무한 재발급을 막는 규칙은 [errors.md의 인증 쪽 에러 코드](errors.md)에 있습니다. **401 중에 재발급을 시도하는 것은 `ACCESS_TOKEN_EXPIRED` 하나뿐**이고, 나머지 401은 바로 로그인 화면으로 보냅니다.

<a id="auth-user"></a>
## 내 기능에서 로그인한 사용자 쓰기

로그인 필터가 `Authorization: Bearer <Access Token>`을 확인해서 로그인한 사용자를 넣어 줍니다. 컨트롤러는 아래처럼 받기만 하면 됩니다.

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
- 로그인한 요청은 모든 로그 줄에 회원 번호가 함께 찍힙니다 (`[요청 ID,회원 번호]`).
- **로컬에서 실제 토큰으로 불러 보기**: `POST /api/auth/signup`으로 가입하고 `POST /api/auth/login`으로 받은 `accessToken`을 Swagger 화면의 [Authorize] 버튼에 넣습니다 (HTTP 클라이언트라면 `Authorization: Bearer ...` 헤더). 로컬 `.env`에 `JWT_SECRET`(32자 이상 아무 값)이 있어야 서버가 뜹니다 ([.env.example](../.env.example)).

<a id="suspension"></a>
## 관리자 정지·해제 입구

관리자 기능(회원 정지·해제, 신고 처리의 정지, 경고 3회 자동 정지)은 `users`를 직접 고치지 않고 `AuthFacade`를 부릅니다 ([admin.md "정지"](admin.md#suspension)).

```java
authFacade.suspend(memberId, appTime.now().plus(Duration.ofDays(7))); // until이 null이면 기한 없는 정지
authFacade.unsuspend(memberId);
```

| 메서드 | DB (부르는 쪽 트랜잭션 안) | 커밋 뒤 (로그인 기능이 처리) |
|---|---|---|
| `suspend(userId, until)` | `status = SUSPENDED`, `suspended_until = until`. 이미 정지 중이면 기한을 새 값으로 바꿈 | ① Redis `suspended:{userId}` 기록 (값은 기한, TTL은 남은 기간. 기한 없는 정지는 값 `permanent`, TTL 없음) ② Refresh Token(`refresh:{userId}`) 삭제 ③ 접속 중이면 close **4007 `ACCOUNT_SUSPENDED`** |
| `unsuspend(userId)` | `status = ACTIVE`, `suspended_until = NULL`. 정지 중이 아니면 그대로 (오류 아님) | Redis `suspended:{userId}` 삭제 |

- **부르는 쪽 트랜잭션에 합류합니다.** 메서드는 DB만 바꾸고 `MemberSuspendedEvent`·`MemberUnsuspendedEvent`를 발행하며, Redis 처리와 연결 종료는 그 트랜잭션이 커밋된 뒤에 합니다 ([커밋 뒤에 실행할 일](../CONVENTIONS.md#after-commit)). 그래서 같은 트랜잭션에서 조치 이력을 남기다 롤백되면 정지도, 뒤따르는 처리도 일어나지 않습니다.
- 표시를 먼저 쓰고 연결을 닫습니다. 연결이 닫히자마자 남은 Access Token으로 다시 CONNECT해도 거부됩니다.
- 커밋 뒤 처리는 이벤트의 값이 아니라 **DB를 다시 읽어** Redis 표시를 맞춥니다. 정지와 해제가 거의 동시에 커밋돼 처리 순서가 뒤바뀌어도 마지막에 커밋된 상태를 따릅니다 (그사이 해제됐으면 로그인 기록과 연결도 그대로 둠).
- 커밋 뒤 처리가 실패하면 로그를 남기고 한 번 다시 시도합니다. 그래도 실패하면 DB가 기준이라 피해는 최대 30분(Access Token 수명)입니다. 이 실패는 부르는 쪽에 예외로 전하지 않습니다.
- 관리자 보호(관리자는 정지할 수 없음, `403 ADMIN_TARGET_FORBIDDEN`)와 사유 확인은 부르는 쪽이 먼저 합니다. 이 입구는 역할을 보지 않습니다.

| 경우 | 던지는 것 | 그대로 두면 |
|---|---|---|
| 없는 회원 | `BusinessException(CommonErrorCode.NOT_FOUND)` | `404 NOT_FOUND` |
| 탈퇴한 회원 (정지·해제 모두) | `BusinessException(AuthErrorCode.MEMBER_WITHDRAWN)` | `409 MEMBER_WITHDRAWN` "탈퇴한 회원입니다" |
| `until`이 지금이거나 지난 시각 | `IllegalArgumentException` | `500` (부르는 쪽이 요청을 검증해 막습니다) |

## 토큰

| | Access Token | Refresh Token |
|---|---|---|
| 보관 | **프론트 메모리** (변수·상태). `localStorage`·`sessionStorage`·쿠키에 넣지 않음 | `refresh_token` 쿠키 (`HttpOnly`, `Path=/api/auth`). JS에서 읽을 수 없음 |
| 보내는 법 | `Authorization: Bearer <토큰>` | 브라우저가 재발급·로그아웃 요청에 자동으로 실음 |
| 기간 | 30분. 만료 1~2분 전에 미리 재발급 | 마지막으로 쓴 날부터 14일 (재발급할 때마다 연장) |

- 로그인 응답의 `accessTokenExpiresAt`은 UTC(`Z`)이고 토큰 안의 만료 시각과 같습니다. 프론트는 이 값으로 미리 재발급할 때를 정합니다.
- Access Token이 만료되면(30분) [재발급](#refresh)으로 새 토큰을 받습니다. 만료 1~2분 전에 미리 재발급하고, 그래도 `401 ACCESS_TOKEN_EXPIRED`를 받으면 재발급한 뒤 원래 요청을 한 번 다시 보냅니다.
- 새로고침하면 메모리의 Access Token이 사라지므로, 앱이 처음 뜰 때 재발급을 한 번 불러 로그인 상태를 되살립니다 (`startAuth`). 구글 로그인의 `/oauth/callback`도 이것으로 Access Token을 받습니다.
- 로그인이 끝나면(로그아웃, 재발급 401·403, 그 밖의 401) 프론트는 토큰과 서버 데이터 캐시를 버리고 실시간 연결도 멈춥니다. 같은 탭에서 다음 사람이 로그인해 섬 화면에 들어오면 새로 연결합니다 ([실시간 연결](#realtime)).
- 한 탭 안에서 여러 요청이 동시에 401을 받으면 **재발급은 한 번만** 보내고, 나머지는 그 결과를 기다렸다가 다시 보냅니다. REST와 STOMP도 같은 재발급 함수를 씁니다 (Refresh Token은 쓸 때마다 바뀌어서, 따로 거의 동시에 재발급하면 늦은 쪽이 10초 유예 안이어야 통과합니다).
- Access Token에는 회원 번호, 권한, 로그인을 구분하는 ID만 들어 있고 닉네임·이메일은 없습니다. 프론트는 토큰을 풀어서 쓰지 않고, 내 정보는 `GET /api/me`로 받습니다.
- 서버는 토큰을 `HS256`으로 서명합니다. 키는 환경변수 `JWT_SECRET`(32바이트 이상)이고, 없거나 짧으면 서버가 뜨지 않습니다.

<a id="realtime"></a>
## 실시간 연결

실시간 연결(STOMP)의 연결·재연결·종료 코드 처리는 [② 멀티플레이 이동 동기화](world.md#ws-session)에 있고, 여기는 로그인 쪽 프론트가 언제 연결하고 끊긴 뒤 화면을 어떻게 하는지입니다.

- **섬 화면에 들어올 때 연결합니다.** 로그인하자마자 연결하지 않는 것은, 사용자당 연결이 하나라서 관리자 화면만 연 탭이 연결하면 섬을 연 다른 탭이 "다른 탭에서 접속 중"으로 밀려나기 때문입니다. 실시간 기능은 모두 섬 화면에 있습니다.
- 섬 화면을 떠나도(관리자 화면 등) 끊지 않습니다. 끊는 곳은 로그인이 끝날 때 한 곳입니다.
- 스스로 멈춘 연결(다른 탭, 관리자 강제 종료 등)은 섬 화면에 다시 들어와도 저절로 잇지 않습니다.

끊긴 이유별 화면:

| 끊긴 이유 | 화면 |
|---|---|
| 4002 `TOKEN_INVALID`, 4005 `LOGGED_OUT`, 4007 `ACCOUNT_SUSPENDED` | [재발급](#refresh)을 한 번 불러 서버의 이유대로 로그인 화면으로 보냅니다 ("로그인이 끝났어요", 재사용 감지, 기한이 든 정지 문구). 끊김 신호에는 정지 기한이 없지만 재발급의 `403`에는 있습니다. 재발급이 성공하면(아직 로그인 중) 한 번만 다시 연결합니다. 재발급 응답을 받지 못하면 로그인은 그대로 두고 아래의 [다시 연결]을 보여 줍니다 |
| 4004 `OTHER_DEVICE_LOGIN` | 로그인 화면으로 보내고 "다른 기기에서 로그인되었어요. 이 기기에서 쓰려면 다시 로그인해 주세요."를 보여 줍니다. 이 기기의 Refresh Token은 이미 무효라 로그아웃 요청은 보내지 않습니다 |
| 4003 `REPLACED` | 섬 화면 왼쪽 위에 "다른 탭에서 섬을 열었어요. 실시간 연결은 한 탭에서만 쓸 수 있어요." + [이 탭에서 계속하기]. 저절로 다시 잇지 않고, 누르면 다시 연결해 다른 탭 쪽이 이 안내를 받습니다 |
| 4008 `FORCE_DISCONNECTED` | "관리자에 의해 접속이 종료되었습니다. 새로고침하면 다시 들어올 수 있어요." + [새로고침]. 저절로 다시 잇지 않습니다 ([관리자](admin.md#force-logout)) |
| 연결 실패(재발급 뒤에도 거부, 반복해서 닫힘), 정상 화면에서는 생기지 않는 거부 | "실시간 연결이 끊겼어요." + [다시 연결] |
| 다시 연결하는 중 (네트워크 끊김, 재발급 포함) | "다시 연결하는 중…"을 작게 보여 줍니다 |

- **서버와 끊긴 동안(위 표의 마지막 두 줄)에는 이 안내 하나만 띄웁니다.** 같은 이유로 함께 실패한 "내 정보를 불러오지 못했어요", 섬 정보 오류, [음성·화상](media.md)이 꺼졌다는 안내는 감춥니다. 받지 못한 정보는 끊긴 동안에도 10초마다, 다시 붙으면 바로 저절로 다시 받고, 음성·화상만 [다시 연결]을 누르게 안내합니다. 서버가 이유를 준 오류(정지 등)와 저장·로그아웃 실패는 끊긴 동안에도 보여 줍니다.
- 4006 `ISLAND_ACCESS_REVOKED`(섬에서 나감·내보내짐)의 화면 이동은 섬 입장과 함께 붙입니다.
- 개발용 화면(`/dev/...`)은 넣은 토큰으로 따로 연결하므로, 그 연결이 끊겨도 앱의 로그인은 건드리지 않습니다.

<a id="redis-keys"></a>
## 다른 기능이 쓰는 Redis 키

로그인 필터가 요청마다 두 키를 읽어 정지와 강제 로그아웃을 바로 반영합니다. **관리자 정지·권한 회수처럼 이 키를 쓰는 기능은 아래 형식을 그대로 따릅니다.** 키 이름은 직접 적지 않고 `SecurityRedisKeys.suspended(userId)`, `SecurityRedisKeys.tokenRevokedBefore(userId)`로 만듭니다.

| 키 | 값 | TTL | 필터 동작 |
|---|---|---|---|
| `suspended:{userId}` | 정지 기한, UTC ISO-8601 (예: `2026-12-11T00:00:00Z`) | 정지 기간 | 있으면 `403 ACCOUNT_SUSPENDED` (문구의 "~까지"에 이 값을 씀) |
| `token-revoked-before:{userId}` | epoch **초** (예: `1796342400`) | 30분 (Access Token 최대 수명). 탈퇴는 60분 | 토큰의 발급 시각(`iat`, 초)이 이 값 **이하**면 `401 ACCESS_TOKEN_INVALID` |

- **기한 없는 정지**는 `suspended:{userId}`의 값을 `permanent`로 TTL 없이 씁니다 ([정지·해제 입구](#suspension)). 값이 시각이 아니면 필터는 기한 없는 정지로 보고 문구에서 기한을 뺍니다.
- 값이 시각이고 **이미 지났으면 필터는 그 키를 무시합니다.** 로그인이 정지를 푸는 기준(기한이 지금과 같거나 이전)과 같아서, TTL이 기한보다 조금 늦게 끝나도 막 풀린 회원이 막히지 않습니다.
- `token-revoked-before:{userId}`를 지금 쓰는 곳은 [회원 탈퇴](#withdrawal) 하나입니다 (`auth.repository.TokenRevocationStore`). 탈퇴는 값을 30분 뒤로 써서 그 회원의 토큰을 다시 로그인한 것까지 모두 막습니다. 다시 로그인할 수 있어야 하는 강제 로그아웃(권한 회수)은 값을 지금으로 씁니다.
- `token-revoked-before:{userId}`는 **초 단위**라서, 강제 로그아웃과 같은 초에 다시 로그인한 토큰도 한 번 막힙니다 (다시 로그인하면 됩니다). 값이 숫자가 아니면 필터는 그 회원의 토큰을 모두 막습니다.
- 두 키로 막는 것은 **로그인이 필요한 API뿐**입니다. 로그인 없이 부르는 API(가입, 로그인, 구글 로그인·구글 가입, 재발급, 로그아웃)는 각 API가 DB를 보고 판단합니다.
- Redis에 문제가 생겨 두 키를 읽지 못하면 필터는 토큰 서명만 확인하고 통과시킵니다 (WARN 로그). 호출 횟수 제한과 같은 방향입니다. 연결이 끊긴 동안에는 기다리지 않고 바로 통과시키고, 응답이 없을 때는 2초까지만 기다립니다.
- 정지는 DB(`users.status`, `suspended_until`)에도 기록합니다. 키는 이미 발급된 토큰을 바로 막기 위한 것이고, 로그인할 때는 DB를 봅니다.
