<a id="admin"></a>
# ⑧ 관리자

> **담당: DOHYEON0330 (신고·경고·채팅 관리는 weenybeeny03, 문의·공지와 결제·재화 관리는 Leedong77)** · 코드는 맡은 사람의 패키지에 둡니다: 화면 틀·대시보드·회원 관리·조치 이력·문의·공지는 `admin`, 신고·경고·채팅 관리(메시지 가리기, 금칙어)는 `chat`, 결제·재화 관리는 `shop` ([CONVENTIONS.md 패키지](../CONVENTIONS.md#패키지와-기능끼리-부르는-방법)). 주소(`/api/admin/**`)는 아래 표 그대로입니다. · 팀장의 설계에서 이 기능 부분을 옮긴 문서입니다. 설계를 바꿔야 하면 팀장과 상의한 뒤 이 파일을 PR로 고칩니다. 코드 규칙은 [CONVENTIONS.md](../CONVENTIONS.md)에 있습니다.

팀원 제안서(2026-12-03)를 바탕으로 정리했습니다. 우선순위는 1순위부터 만들고, 아래 원칙은 순위와 관계없이 처음부터 지킵니다.

## 기본 원칙

**권한**
- `users.role`: `USER` / `ADMIN`. Access Token에 `role` 클레임을 넣고, **`/api/admin/**`은 서버에서 `ADMIN`만 허용**합니다. 프론트의 `/admin` 화면은 같은 React 앱 안의 페이지이고, 메뉴를 숨기는 것은 편의일 뿐 권한 판단은 서버가 합니다.
- 관리자 계정은 회원가입으로 만들지 않습니다. 일반 회원으로 가입한 뒤 **처음 관리자 지정만** DB에서 직접 `role`을 바꿉니다. 바뀐 권한은 다음 토큰 발급부터 반영됩니다.
- **관리자 권한 회수는 즉시 반영합니다.** `role`은 토큰에 들어 있어서 그냥 DB만 바꾸면 남은 Access Token으로 최대 30분 동안 관리자 API를 쓸 수 있습니다. 그래서 회수는 DB를 직접 고치지 않고 **권한 변경 API로만** 하고, 이 API는 [강제 로그아웃](#force-logout)을 함께 실행합니다. 권한 변경 API(3순위)를 만들기 전에 회수해야 하면, DB 수정 후 서버의 같은 처리를 부르는 관리용 명령을 씁니다.

**관리자도 개인 기록은 보지 못합니다**
- 일정 제목·내용, [여행 계획](trip.md#trip), [하루 기록](record.md#daily-record), 귓속말·근접 말풍선(원래 저장 안 함)은 관리자 화면에서 조회할 수 없습니다. **건수 같은 통계까지만** 봅니다.
- 예외는 신고된 전체 채팅이고, 신고할 때 복사해 둔 원문만 봅니다.
- 관리자 API에 일정·하루 기록 내용을 돌려주는 경로를 **처음부터 만들지 않습니다** (하루 기록 API에 `userId`가 없는 것과 같은 방식).

**신고 대상은 저장되는 것만**
- 근접 말풍선과 귓속말은 서버에 저장하지 않으므로 신고 대상이 아닙니다. 대상은 **사용자(닉네임·프로필)와 전체 채팅 메시지**입니다.
- 신고하는 곳은 두 군데입니다. 메시지는 [섬 채팅] 목록에서 그 메시지에 붙은 [신고]로, 사용자는 [섬 관리]의 "섬 사람들"에서 그 사람의 [신고]로 엽니다 ([섬 관리](island.md#island-members)). 저장되지 않는 말로 신고할 때는 언제 어떤 말을 들었는지 설명에 적도록 창에서 안내합니다.
- 신고할 때 메시지 내용을 신고 기록에 함께 복사해 두어, 원본이 지워져도 처리할 수 있게 합니다.
- 메시지는 **그 메시지가 있는 섬의 멤버만** 신고할 수 있습니다. 멤버가 아니면(나간 섬 포함) 없는 메시지와 같은 `404 NOT_FOUND`로 답합니다. `403`으로 나누면 번호를 넣어 보며 다른 섬에 그 메시지가 있는지 알아낼 수 있고, 남의 섬 대화가 관리자 화면에 복사되기 때문입니다.
- 자기 자신은 신고할 수 없습니다 (`400 INVALID_INPUT`).

**운영 규칙**
- **관리자 보호**: 관리자는 자기 자신이나 다른 관리자를 정지·경고할 수 없습니다 (`403 ADMIN_TARGET_FORBIDDEN`). 재화 지급·회수는 **자기 계정에만** 할 수 없습니다 (같은 코드). 다른 관리자 계정은 테스트용 지급처럼 필요할 수 있어 막지 않고, 조치 이력에 남습니다.
- **정지 해제**: `status`를 `ACTIVE`로, `suspended_until`을 비우고 **Redis `suspended:{userId}`도 함께 지웁니다.** 지우지 않으면 TTL이 끝날 때까지 계속 403이 납니다.
- **중복 신고 방지**: 같은 사람이 같은 대상을 다시 신고할 수 없습니다 (`(reporter_id, target_type, target_id)` unique, `409 ALREADY_REPORTED`). 신고와 문의 작성은 **사용자별 호출 횟수도 제한**합니다 (예: 1시간 10건, `429`). 관리자 화면을 도배하는 것을 막기 위해서입니다.
- **경고**: 신고 처리에서 "경고"를 고르면 `warnings`에 쌓입니다. 알림 기능(3순위)이 생기기 전에는 **로그인 후 첫 화면 배너**로 보여 주고(섬 화면 왼쪽 위 맨 위), "관리자에게 경고를 받았습니다"와 동그란 [?] 버튼만 있습니다. **[?]를 누르면 "받은 경고" 창이 열려 까닭을 보여 주고, 창이 보여 준 경고는 확인한 것이 되어 배너가 사라집니다** ([메뉴]의 [받은 경고]로 열어도 같음). 접속 중이면 `/user/queue/notifications`로 바로 띄웁니다. **경고 3회가 되면 자동으로 7일 정지**합니다 (횟수·기간은 설정값, 팀에서 조정). 확인한 뒤에도 받은 경고는 섬 화면 오른쪽 위 [메뉴]의 **[받은 경고] 창**에서 다시 볼 수 있습니다: 위쪽에 "받은 경고 N번 · M번이 되면 D일 정지", 그 아래 받은 날과 사유를 최근 것부터 보여 주고, 없으면 "받은 경고가 없어요"라고 알립니다. 확인한 것을 서버에 저장하지 못하면 창에 그렇게 알리고 배너를 남기며, 창을 다시 열면 다시 저장합니다. 창은 `features/chat`의 `MyWarningsDialog`(`open`·`onClose`)입니다.
- **환불**: 재화 패키지만 환불할 수 있고, 충전한 재화를 쓰지 않았을 때만 됩니다. 재화를 먼저 회수한 뒤 토스에 취소를 요청하고, 토스가 거절하면 되돌립니다 ([⑦ 결제와 상점](shop.md#payment)).
- **조치 이력**: 정지, 해제, 경고, 신고 처리, 메시지 가리기, 금칙어 변경, 공지 작성·수정·삭제, 문의 답변, 환불, 재화 지급·회수, 권한 변경, 강제 접속 종료를 모두 `admin_actions`(관리자, 대상, 종류, 사유, 시각)에 남깁니다. 이 테이블은 **수정·삭제 API가 없습니다.**
  - 환불(`REFUND`)은 **환불을 시도한 기록**입니다. 토스가 거절해 되돌렸는지는 주문 상태와 재화 내역(`REFUND_ROLLBACK`)으로 봅니다 ([⑦ 결제와 상점](shop.md#payment)).
- **섬은 관리자가 지우지 않습니다.** 섬을 지우면 섬원 모두의 공유 일정이 함께 사라지기 때문입니다. 섬은 섬장이 회원 탈퇴할 때만 함께 삭제됩니다 (제안서의 "비활성 섬 정리"와 "강제 해체"는 넣지 않음).

## 기능과 우선순위
| 순위 | 기능 | 사용자 | 관리자 |
|---|---|---|---|
| **1** | 계정 관리 | 내 정보 보기(`GET /api/me`), 회원 탈퇴 | 회원 검색·목록·상세(닉네임, 가입일, 상태, 경고 수, 소속 섬 수), 정지(기간·사유)·해제 |
| **1** | 신고 | 사용자 또는 전체 채팅 메시지 신고 (사유 선택 + 설명) | 신고 목록(미처리 먼저), 처리: 기각 / 경고 / 정지, 복사된 원문 확인, 신고된 회원의 상세로 가기 |
| **1** | 문의 | 문의 작성, 내 문의와 답변 보기 | 문의 목록, 답변, 처리 상태(`OPEN` / `ANSWERED` / `CLOSED`) |
| **1** | 공지사항 | 공지 목록·상세, 안 읽은 새 공지 표시 | 공지 작성·수정·삭제, 상단 고정 |
| **1** | 대시보드 | - | 가입자 수, 오늘 접속자, 섬 수, 미처리 신고·문의 건수, 오늘 AI 호출 수·사용률 |
| **1** | 조치 이력 | - | `admin_actions` 조회 (관리자·종류·기간으로 거르기) |
| **2** | AI 섬지기 사용량 | [⑨](ai.md#ai) | 오늘·최근 7일 호출 수, 결과별 건수, **무료 한도 대비 사용률**, 실패 로그 |
| **2** | 결제와 재화 | [⑦](shop.md#payment) | 결제 내역, 환불, 재화 지급·회수(사유 필수), 사용자별 재화 내역 |
| **2** | 채팅 관리 | 전체 채팅 보내기 | 메시지 가리기, 금칙어 등록·삭제 |
| **3** | 섬 조회 | - | 섬 목록·멤버 목록 (일정·여행 계획·채팅 내용은 볼 수 없음) |
| **3** | 접속 세션 | - | 현재 접속자 목록, 강제 접속 종료 |
| **3** | 권한 | - | 관리자 권한 부여·회수 (회수 즉시 반영) |
| **3** | 이용약관, 알림, 공통 코드, 로그, 탈퇴 분석 | 약관 동의, 알림 받기, 탈퇴 사유 선택 | 약관 버전 관리, 전체 알림, 신고 사유·문의 유형 관리, 에러 로그, 탈퇴 사유 통계 |

- **신고 사유** (weenybeeny03)
  - 사유는 `ABUSE`(욕설·비방), `SPAM`(도배·광고), `SEXUAL`(음란물), `IMPERSONATION`(사칭), `ETC`(기타)로 고정합니다. 괄호 안이 화면에 보이는 이름입니다. 사유 관리(3순위)가 생기기 전까지 바꾸려면 enum과 마이그레이션의 CHECK 제약을 함께 고칩니다.

- **문의** (Leedong77)
  - 회원은 섬 화면 오른쪽 위 [메뉴]의 [내 문의]에서 문의를 작성하고 본인의 문의와 답변을 확인합니다.
  - 유형은 `ACCOUNT`(계정), `PAYMENT`(결제·재화), `BUG`(오류 신고), `SUGGESTION`(제안), `ETC`(기타)로 고정합니다. 유형 관리(3순위)가 생기기 전까지 바꾸려면 enum과 마이그레이션의 CHECK 제약을 함께 고칩니다.
  - 제목은 줄바꿈 없이 1~100자, 내용은 1~2000자입니다 (앞뒤 공백을 뺀 뒤 셈, 이모지도 한 글자). 공백만 있거나 제어 문자가 있으면 `400 INVALID_INPUT`입니다 (내용의 줄바꿈·탭은 됨. NUL은 DB가 저장하지 못함). 줄바꿈 없는 공백(U+00A0)·폭 없는 공백(U+200B)·BOM·한글 채움 문자처럼 보이지 않는 글자로만 된 글도 공백만 있는 것으로 봅니다.
  - 사용자는 문의를 **고치거나 지울 수 없습니다.** 관리자가 읽는 중에 내용이 바뀌거나 답변한 문의가 사라지지 않게 하기 위해서입니다. 덧붙일 내용은 새 문의로 씁니다.
  - 문의 등록에 선택 항목 `requestId`(UUID)를 보낼 수 있습니다. 같은 회원이 같은 번호와 내용으로 재시도하면 기존 문의를 반환하며 작성 제한에 다시 세지 않습니다. 같은 번호에 다른 내용은 `409 CONFLICT`입니다.
  - 쓰기 제한은 두 가지입니다: 1시간에 10건(`429`), 그리고 **답변을 기다리는(`OPEN`) 문의는 한 사람당 5개까지**(`409 TOO_MANY_OPEN_INQUIRIES`). 시간 제한만으로는 하루 240건까지 쌓일 수 있어서 둘 다 둡니다. 시간당 횟수는 실제로 써진 문의만 셉니다 (열린 문의가 꽉 차 `409`를 받은 시도는 세지 않음). 동시에 온 요청이 함께 한도를 넘지 않게, 문의를 쓸 때 그 회원의 쓰기를 트랜잭션 동안 한 줄로 세웁니다 (PostgreSQL advisory lock).
  - 상태 규칙(DB CHECK): `OPEN`은 답변이 없고, `ANSWERED`는 답변이 있습니다. `CLOSED`는 답변 없이도 닫을 수 있습니다 (스팸 등). 답변·답변 관리자·답변 시각은 함께 있거나 함께 없습니다.
  - 사용자에게 답변한 관리자는 보여 주지 않습니다 (관리자 화면에서만 보임). 제목·내용·답변은 공지처럼 **일반 텍스트로만** 보여 주고 HTML로 그리지 않습니다.
  - 미처리 문의 수(대시보드)는 `status = 'OPEN'`인 문의 수입니다.
  - **관리자 답변**: 답변하면 `ANSWERED`가 됩니다 (답변 없이 닫은 문의도 답하면 다시 열림). **이미 답변이 있으면 덮어쓰지 않고 `409 CONFLICT`**입니다. 덮어쓰면 처음 답변이 남지 않고, 두 관리자가 동시에 답할 때 나중 답변이 말없이 덮어쓰기 때문입니다. 답변은 내용과 같은 규칙으로 1~2000자입니다.
  - **처리 상태 바꾸기**: 닫기(`CLOSED`)는 언제나 됩니다. 닫은 문의를 다시 열 때는 답변이 없으면 `OPEN`, 있으면 `ANSWERED`로만 됩니다 (위 DB CHECK와 같은 규칙). 맞지 않으면 `409 CONFLICT`입니다 (대개 그사이 다른 관리자가 답변한 경우라 화면을 새로고침합니다). 지금과 같은 상태로 바꾸면 아무것도 하지 않습니다.
  - **종료 사유**: 닫을 때 사유를 한 줄로 남길 수 있습니다 (비워도 됨, 1~200자, 제목과 같은 글자 규칙). 관리자 상세에만 보이고 회원에게는 보여 주지 않습니다 (스팸·광고처럼 회원에게 할 말이 아닌 메모라서). 닫힌 문의에만 있고(DB CHECK), 다시 열거나 답하면 지웁니다. 이미 닫힌 문의를 또 닫으면 아무것도 하지 않으므로 사유도 바뀌지 않습니다.
  - 답변과 상태 바꾸기는 문의 행을 잠그고(`FOR UPDATE`) 읽습니다. 잠그지 않으면 두 관리자가 함께 답할 때 둘 다 저장되거나, 옛 값을 읽은 쪽의 닫기가 먼저 단 답변을 지웁니다.
  - 답변은 `INQUIRY_ANSWER`(사유는 문의 제목), 상태 바꾸기는 `INQUIRY_STATUS_CHANGE`(사유는 `OPEN → CLOSED`처럼 바뀐 상태, 종료 사유가 있으면 `OPEN → CLOSED: 광고`)로 조치 이력에 남깁니다. 같은 상태로 바꾼 요청은 남기지 않습니다.
- **공지사항** (Leedong77): `notices` (제목, 내용, 상단 고정 여부, 작성 관리자, 지운 시각·관리자, 만든·고친 시각)
  - 회원은 섬 화면 오른쪽 위 [메뉴]의 [공지사항]에서 공지 목록과 상세를 확인합니다.
  - 내용은 **일반 텍스트로만 보여 주고 HTML로 그리지 않습니다** (관리자 계정이 털려도 공지로 스크립트를 심지 못하게). 새 공지 표시는 마지막으로 본 공지 시각을 프론트(localStorage)에 두고 목록의 `createdAt`과 비교하는 정도로 충분합니다.
  - 제목은 줄바꿈 없이 1~100자, 내용은 1~5000자입니다. 문의와 같은 규칙으로 셉니다 (앞뒤 공백 제거, 제어 문자 없음, 내용의 줄바꿈·탭은 됨).
  - **지우면 행을 남기고 지운 표시만 합니다** (`deleted_at`, `deleted_by`). 털린 관리자 계정으로 올렸다 지운 공지도 무엇이었는지 남게 하기 위해서입니다. 지운 공지는 목록·상세에서 빠지고(404) 고칠 수도 없습니다. 지우면 고정도 풀립니다 (DB CHECK).
  - **고정은 3개까지**입니다. 넘으면 `409 TOO_MANY_PINNED_NOTICES`입니다. 고정은 쓰기·고치기 요청의 `pinned`로 정하고 따로 고정 API는 없습니다. 두 관리자가 동시에 고정해도 한도를 넘지 않게 고정을 바꾸는 요청은 한 줄로 세웁니다 (PostgreSQL advisory lock).
  - 고치기와 지우기는 공지 행을 잠그고 읽습니다. 고치는 중에 다른 관리자가 지우면 고치기는 지운 공지로 보고 404입니다 (읽어 둔 옛 값으로 저장해 지운 공지를 되살리지 않게).
  - 고치기에서 제목이 바뀌었으면 조치 이력 사유를 `이전 제목 → 새 제목`으로 남깁니다 (고친 뒤 지워도 무엇이었는지 남게).
  - 두 관리자가 같은 공지를 동시에 고치면 나중에 저장한 쪽이 남습니다.
  - 작성한 관리자는 사용자에게 보여 주지 않습니다. 관리자 화면도 목록·상세는 사용자 API를 씁니다.
  - 쓰기·고치기·지우기는 모두 같은 트랜잭션에서 조치 이력에 남깁니다 (`NOTICE_CREATE`·`NOTICE_UPDATE`·`NOTICE_DELETE`, 대상 `NOTICE`, 사유는 공지 제목).
- **대시보드 숫자 채우기**: 가입자 수·오늘 가입자·섬 수(`IslandFacade.countIslands`)·오늘 접속자(`WorldFacade.countTodayVisitors`)·미처리 신고(`ChatFacade.countOpenReports`, 처리 전인 `OPEN` 신고 전체)·미처리 문의(`OPEN` 문의 수)·오늘 AI 호출을 셉니다. 오늘 접속자는 Redis를 읽지 못하면 `null`이고 화면은 "준비 중"으로 보여 줍니다.
- **대시보드 오늘 접속자**: 섬 입장 메시지를 받을 때 Redis HyperLogLog `dau:{yyyyMMdd}`에 `PFADD userId`로 넣고 `PFCOUNT`로 셉니다. 사람 수만 세고 누가 들어왔는지는 남기지 않습니다 (TTL 8일). Redis를 읽지 못하면 이 칸만 `null`입니다 ([world.md](world.md#ws-session)).
- **메시지 가리기**: `chat_messages.blinded = true`로 바꾸고 원문은 지우지 않습니다 (신고 처리 근거). 기록 조회 API는 가린 메시지의 내용 대신 "관리자가 가린 메시지입니다"를 돌려주고, 접속 중인 섬원에게는 `/topic/island/{islandId}/chat`으로 `{ "type": "BLINDED", "messageId": 99 }`를 보내 화면에서도 바로 가립니다.
- **금칙어**: `banned_words`를 서버 메모리에 캐시하고 바꿀 때 다시 읽습니다. 전체 채팅·근접 말풍선·귓속말을 보낼 때 금칙어를 `***`로 바꿔서 전달합니다 (막지 않고 가림). 글자 사이에 폭 없는 글자(U+200B 등)를 끼워도 건너뛰고 맞춰서 가립니다. 빈칸으로 보이는 글자(공백 등)는 건너뛰지 않습니다. 닉네임은 가입할 때 `400 INVALID_INPUT`으로 거부합니다 (닉네임 변경 기능은 범위 밖).

<a id="force-logout"></a>
## 강제 로그아웃과 강제 접속 종료
정지 외에도 **남은 Access Token까지 바로 막아야 하는 경우**가 있습니다: 관리자 권한 회수, 회원 탈퇴. 둘 다 같은 처리를 씁니다.

| 처리 | 내용 |
|---|---|
| Refresh Token 삭제 | Redis `refresh:{userId}` 삭제 → 재발급 401, WebSocket 재접속도 familyId 불일치로 거부 |
| 남은 Access Token 차단 | Redis `token-revoked-before:{userId}` = 지금 시각 (TTL = Access Token 최대 수명 30분). JWT 필터가 토큰의 `iat`가 이 값 이하면 **401 `ACCESS_TOKEN_INVALID`** → 로그인 화면 |
| 접속 중인 연결 | close **4005 `LOGGED_OUT`**으로 닫음 |

- JWT 필터는 `suspended:{userId}`와 `token-revoked-before:{userId}`를 **`MGET` 한 번**으로 같이 읽어서 Redis 왕복을 늘리지 않습니다 (로그인 기능).
- DB를 바꾼 뒤에 따라오는 Redis 정리, 연결 종료, 알림은 **커밋된 뒤에만** 실행합니다 ([커밋 뒤에 실행할 일](../CONVENTIONS.md#after-commit)).
- **강제 접속 종료**(3순위)는 이것과 다릅니다. 로그인은 그대로 두고 지금 연결만 close **4008 `FORCE_DISCONNECTED`**로 닫습니다. 프론트는 "관리자에 의해 접속이 종료되었습니다"를 보여 주고 **자동으로 재연결하지 않습니다** (새로고침하면 다시 들어올 수 있음). 멈춘 세션이나 유령 아바타를 정리하는 용도이고, 사람을 막으려면 정지를 씁니다.

<a id="suspension"></a>
## 정지
정지는 **즉시** 효과가 있어야 합니다. Access Token은 서버에 저장하지 않아 만료(최대 30분)까지 유효하므로, 다음처럼 막습니다.

| 시점 | 처리 |
|---|---|
| 정지하는 순간 | `users.status = SUSPENDED`, `users.suspended_until` 기록 → **커밋 후**([규칙](../CONVENTIONS.md#after-commit)) Redis Refresh Token 삭제, Redis에 `suspended:{userId}` 기록(TTL = 정지 기간), 접속 중이면 WebSocket을 **close 4007 `ACCOUNT_SUSPENDED`**로 닫음 |
| 남아 있는 Access Token으로 API 호출 | JWT 필터가 `suspended:{userId}`를 확인해 **403 `ACCOUNT_SUSPENDED`** |
| 남아 있는 Access Token으로 WebSocket 재접속 | STOMP CONNECT 검사에서도 같은 키를 확인해 거부. 이게 없으면 닫힌 직후 다시 붙을 수 있음 |
| 로그인 · 구글 로그인 · 재발급 | 403 `ACCOUNT_SUSPENDED` (구글 로그인은 `/login?error=ACCOUNT_SUSPENDED`) |
| 정지 기간이 끝남 (기한 없는 정지는 TTL 없이 기록) | Redis 키가 TTL로 사라지고, 다음 로그인 때 `suspended_until`이 지났으면 `status`를 `ACTIVE`로 되돌림 |
| 관리자가 해제 | `ACTIVE`로 바꾸고 `suspended_until`을 비우고 **Redis 키 삭제** |

- 섬장이 정지돼도 섬은 그대로 두고 섬원은 계속 씁니다 ([⑥](island.md#island)).

인증 쪽 처리(남은 토큰 막기, 연결 종료)는 로그인 담당(팀장)이 만듭니다. 관리자 기능은 정지·권한 변경을 DB에 반영하고 이벤트를 발행하는 데까지 맡습니다.

- **정지·해제는 `AuthFacade.suspend(userId, until)`·`AuthFacade.unsuspend(userId)`를 부릅니다** ([auth.md "관리자 정지·해제 입구"](auth.md#suspension)). `users`는 로그인 기능의 테이블이라 관리자 쪽이 직접 고치지 않습니다. DB 변경과 이벤트 발행은 이 입구가 하고, 위 표의 커밋 뒤 처리(Refresh Token 삭제, `suspended:{userId}`, close 4007)도 로그인 기능이 맡습니다.
- 정지 API, 신고 처리의 "정지", 경고 3회 자동 정지가 모두 같은 입구를 씁니다. 관리자 보호와 사유 확인을 먼저 하고, 같은 트랜잭션에서 `suspend`와 `AdminFacade.recordAction`을 부릅니다. 조치 이력 저장이 실패해 롤백되면 정지와 커밋 뒤 처리도 일어나지 않습니다.
- 없는 회원은 `404 NOT_FOUND`, 탈퇴한 회원은 `409 MEMBER_WITHDRAWN`입니다. 입구가 던지는 예외를 잡지 않고 그대로 두면 이 응답이 됩니다.
- 조치 이력 사유: 정지는 `7일 정지: 욕설 반복`·`기한 없는 정지: 사칭`처럼 기간과 관리자가 적은 사유, 해제는 `2027-01-01 09:00까지 정지 해제`·`기한 없는 정지 해제`처럼 풀린 정지(한국 시각)입니다. 정지 중이 아닌 회원을 풀면 바뀐 것이 없어 남기지 않습니다.

## 데이터
| 테이블 | 내용 | 제약 |
|---|---|---|
| `reports` | 신고 (신고자, 대상 종류 `USER`/`CHAT_MESSAGE`, 대상 id, 사유(위 "신고 사유"), 설명, **복사한 원문**, 상태 `OPEN`/`DISMISSED`/`WARNED`/`SUSPENDED`, 처리 관리자·시각) | `(reporter_id, target_type, target_id)` unique |
| `warnings` | 경고 (대상, 사유, 신고 id, 확인 시각) | |
| `inquiries` | 문의 (작성자, 유형, 제목, 내용, 답변, 답변 관리자, 답변 시각, 상태, 종료 사유) | 상태와 답변이 맞는지·종료 사유는 닫힌 문의에만 CHECK, `(user_id, id)`·`(status, id)` 인덱스 |
| `notices` | 공지 (제목, 내용, 상단 고정, 작성 관리자, 지운 시각·관리자) | 지운 공지는 고정 아님 CHECK, 보이는 공지만 담은 `(pinned, id)` 인덱스 |
| `banned_words` | 금칙어 | 단어 unique |
| `admin_actions` | 조치 이력 (관리자, 대상 종류·id, 조치 종류, 사유, 시각) | 수정·삭제 없음 |

<a id="record-action"></a>
**조치 이력 남기기**: 관리자 조치를 만드는 기능(신고·채팅 관리, 문의·공지, 결제·재화)은 `AdminFacade.recordAction(adminId, actionType, targetType, targetId, reason)`을 부릅니다. 남긴 조치의 id를 돌려주므로, 재화 지급·회수처럼 다른 기록에 조치를 이어 둘 때 씁니다 (필요 없으면 무시).
- **조치를 저장하는 같은 트랜잭션 안에서** 부릅니다. 조치가 롤백되면 이력도 남지 않습니다. 트랜잭션 밖에서 부르면 예외(`IllegalTransactionStateException`)가 납니다.
- 종류는 `AdminActionType`(정지·해제·경고·신고 기각·메시지 가리기·금칙어 등록·삭제·공지 작성·수정·삭제·문의 답변·상태 변경·환불·재화 지급·회수·권한 변경·강제 접속 종료), 대상은 `AdminTargetType`(`USER`, `REPORT`, `CHAT_MESSAGE`, `BANNED_WORD`, `NOTICE`, `INQUIRY`, `PAYMENT`)입니다. 새 종류가 필요하면 enum과 마이그레이션의 CHECK 제약을 함께 고칩니다.
- `targetId`는 외래 키가 없어 대상이 지워져도 이력은 남습니다. 사유는 앞뒤 공백을 지우고 500자에서 자릅니다.

## API
사용자 쪽 (로그인 필요)

| 메서드 | 경로 | 하는 일 |
|---|---|---|
| GET | `/api/notices?before=&size=` · `/api/notices/{id}` | 공지 목록(고정 먼저) · 상세 (지운 공지는 404) |
| POST | `/api/reports` | 신고 (`targetType`, `targetId`, 사유, 설명). 메시지 신고면 서버가 원문을 복사. 그 섬 멤버가 아니면 `404` |
| POST | `/api/inquiries` | 문의 작성 `{category, title, content, requestId?}` → `201` 상세. 같은 요청 번호에 내용이 다르면 `409 CONFLICT` |
| GET | `/api/inquiries/me?before=&size=` · `/api/inquiries/{id}` | 내 문의 목록 · 상세 (남의 문의는 404) |
| GET | `/api/me/warnings` · `/api/me/warnings?unconfirmed=true` | 내가 받은 경고 전부 (받은 경고 창) · 확인 안 한 것만 (배너용) → `{items, suspendAfter, suspendDays}`, 최근 것부터 |
| POST | `/api/me/warnings/{id}/confirm` | 경고 확인 → 그 경고. 남의 경고와 없는 경고는 404 |

- **공지 목록**: `{pinned: [...], items: [...], hasMore}`. 한 줄은 `{id, title, pinned, createdAt}`입니다. `pinned`는 고정 공지 전부(최근 것부터)이고 첫 쪽에만 담깁니다. `items`는 고정 안 된 공지를 최근 것부터 주고, 다음 쪽은 마지막 항목의 id를 `before`로 넘깁니다 (`size` 1~100, 기본 20).
- **공지 상세**: `{id, title, content, pinned, createdAt, updatedAt}`.
- **문의 상세**: `{id, category, title, content, status, answer, createdAt, answeredAt}`. 답변 전이면 `answer`·`answeredAt`은 `null`입니다.
- **관리자 문의 목록**: `{items: [{id, category, title, status, authorId, authorName, createdAt, answeredAt}], hasMore}`. `authorName`은 탈퇴했으면 "탈퇴한 사용자"입니다.
- **관리자 문의 상세**: `{id, category, title, content, status, authorId, authorName, answer, answeredById, answeredByName, closeReason, createdAt, answeredAt}`. 답변 전이면 답변 값은 모두 `null`입니다. `closeReason`은 닫힌 문의에 남긴 종료 사유이고, 없거나 닫히지 않았으면 `null`입니다 (관리자만 봄).
- **내 문의 목록**: 최근 것부터 `{items: [{id, category, title, status, createdAt, answeredAt}], hasMore}`. 내용과 답변은 상세에서만 줍니다. 다음 쪽은 마지막 항목의 id를 `before`로 넘기고, `size`는 1~100(기본 20)입니다.
- **내 경고**: `{items: [...], suspendAfter, suspendDays}`. 한 줄은 `{id, reason, confirmedAt, createdAt}`입니다. `confirmedAt`은 확인하기 전이면 `null`입니다. `suspendAfter`·`suspendDays`는 자동 정지 기준(경고가 몇 번에 닿으면 며칠 정지, 지금 설정은 3·7)이고 `unconfirmed`와 상관없이 줍니다. 서버 설정값(`app.warning`)이라 화면이 숫자를 적어 두지 않고 이 값을 읽습니다. 어느 신고에서 나왔는지와 누가 신고했는지는 주지 않습니다 (신고한 사람에게 되갚는 일을 막으려고). 확인은 배너를 닫는 것일 뿐 경고가 없어지지 않고, 이미 확인한 경고를 다시 확인해도 처음 확인한 시각이 그대로입니다. 한 사람이 받는 경고가 몇 건뿐이라 쪽을 나누지 않습니다.
- **경고 알림**: 경고가 커밋된 뒤, 받은 사람이 접속 중이면 `/user/queue/notifications`로 `{ "type": "WARNING", "warningId": 7, "reason": "욕설" }`을 보냅니다. 되돌려진 경고는 보내지 않습니다. 놓쳐도 다음 로그인의 배너(`?unconfirmed=true`)가 대신 보여 줍니다.

관리자 (`/api/admin/**`, `ADMIN`만)

| 메서드 | 경로 | 하는 일 | 순위 |
|---|---|---|---|
| GET | `/api/admin/stats` | 대시보드 통계 `{members, todaySignups, todayVisitors, islands, openReports, openInquiries, ai: {calls, providerRequests, dailyLimit, usagePercent}}`. 가입자 수는 탈퇴 회원 제외, 오늘 접속자는 Redis를 읽지 못하면 `null` | 1 |
| GET | `/api/admin/members?query=&status=&before=&size=` · `/api/admin/members/{id}` | 회원 검색·목록(최근 가입 순, `query`는 닉네임 일부·대소문자 무시 또는 숫자면 회원 번호, 30자까지, 응답 `{items, hasMore}`) · 상세(없으면 404 `NOT_FOUND`) | 1 |
| POST | `/api/admin/members/{id}/suspension` | 정지 `{days, reason}` → 회원 상세. `days`는 정수 1~365, `null`이면 기한 없는 정지. 사유는 한 줄 1~200자. 이미 정지 중이면 기한을 새 값으로 바꿈. 관리자(자기 자신 포함)면 403 `ADMIN_TARGET_FORBIDDEN`, 없으면 404, 탈퇴했으면 409 `MEMBER_WITHDRAWN` | 1 |
| DELETE | `/api/admin/members/{id}/suspension` | 정지 해제 → 회원 상세. 정지 중이 아니어도 200 (이력은 남기지 않음). 없으면 404, 탈퇴했으면 409 `MEMBER_WITHDRAWN` | 1 |
| GET | `/api/admin/reports?status=&before=&size=` | 신고 목록. 최근 것부터 `size`개와 `hasMore`를 주고, `before`(앞 쪽 마지막 신고 번호)로 다음 쪽을 받음. "미처리 먼저"는 화면이 `status=OPEN`을 먼저 부르는 것으로 품 (상태로 먼저 정렬하면 번호 순서가 깨져 다음 쪽을 집을 수 없음) | 1 |
| POST | `/api/admin/reports/{id}/resolve` | 신고 처리 (`DISMISS` / `WARN` / `SUSPEND` + 정지 기간) | 1 |
| GET | `/api/admin/inquiries?status=&before=&size=` | 문의 목록, 최근 것부터 (`status`를 비우면 전체, `size` 1~100·기본 20, 응답 `{items, hasMore}`) | 1 |
| GET | `/api/admin/inquiries/{id}` | 문의 상세 (내용·답변, 쓴 회원, 답변한 관리자, 종료 사유) | 1 |
| POST | `/api/admin/inquiries/{id}/answer` | 문의 답변 `{answer}` → 상세 (상태 `ANSWERED`, 이미 답변이 있으면 `409`) | 1 |
| PATCH | `/api/admin/inquiries/{id}` | 처리 상태 변경 `{status, closeReason?}` → 상세 (닫기, 또는 닫은 문의 다시 열기. `closeReason`은 닫을 때만 씀) | 1 |
| POST | `/api/admin/notices` | 공지 작성 `{title, content, pinned}` → `201` 상세 | 1 |
| PUT · DELETE | `/api/admin/notices/{id}` | 공지 수정(세 값 모두 덮어씀, 상세) · 삭제(지운 표시, `204`) | 1 |
| GET | `/api/admin/actions?adminId=&type=&targetUserId=&from=&to=&before=&size=` | 조치 이력, 최신순 (`from`·`to`는 한국 날짜이고 `to`는 그날을 빼고 셈, 둘 다 주면 `to`가 `from`보다 늦어야 하고 아니면 400 `INVALID_INPUT`, `before`는 이전 페이지 마지막 id, `size` 1~100·기본 50, 응답 `{items, hasMore}`) | 1 |
| GET | `/api/admin/ai-usage?days=7` | AI 호출 수·결과별 건수·한도 대비 사용률 | 2 |
| GET | `/api/admin/ai-usage/failures` | AI 실패 로그 | 2 |
| GET | `/api/admin/payments?userId=&status=&before=&size=` | 결제 목록, 최신순 → `{items, hasMore}`. 한 줄은 `{id, orderId, userId, nickname, packageName, amount, currencyAmount, status, approvedAt, canceledAt, createdAt}` (결제 키는 주지 않음). `status`를 주지 않으면 `READY`(결제창만 열고 끝낸 주문)는 빼고, `REFUNDING`은 "환불 확인 필요", `CANCEL_REQUIRED`는 "수동 취소 필요"로 표시. 수동 취소 대상은 주문 번호로 토스에서 확인. `before`는 이전 페이지 마지막 id, `size` 1~100·기본 50 | 2 |
| POST | `/api/admin/payments/{id}/refund` | 환불 `{reason}` (재화 회수 포함) → `{paymentId, status}` (`CANCELED`, 토스 결과를 모르면 `REFUNDING`) | 2 |
| GET | `/api/admin/members/{id}/wallet?before=&size=` | 회원 재화 잔액·내역 → `{userId, balance, entries, hasMore}`. 내역은 최신순 `{id, amount, reason, paymentId, itemId, adminActionId, createdAt}` (관련 결제·아이템·조치 id). 지갑이 없으면(없는 회원, 탈퇴한 회원) 404. `before`·`size`는 결제 목록과 같음 | 2 |
| POST | `/api/admin/members/{id}/wallet/grant` · `/revoke` | 재화 지급 · 회수 `{amount, reason, requestId?}` (수량은 정수 1~1,000,000, 사유 1~200자, 요청 번호는 UUID) → `{userId, balance, replayed}`. 처음 반영하면 `replayed: false`. 같은 관리자가 같은 번호와 내용으로 다시 요청하면 현재 잔액과 `replayed: true`를 돌려주며 재화는 다시 반영하지 않음. 같은 번호로 내용이 다르면 409 `CONFLICT`, 잔액보다 많이 회수하면 409 `INSUFFICIENT_BALANCE`, 지갑이 없으면 404 | 2 |
| POST | `/api/admin/chat-messages/{id}/blind` | 메시지 가리기 | 2 |
| GET · POST | `/api/admin/banned-words` | 금칙어 목록 · 등록 | 2 |
| DELETE | `/api/admin/banned-words/{id}` | 금칙어 삭제 | 2 |
| GET | `/api/admin/islands` · `/api/admin/islands/{id}/members` | 섬 목록 · 멤버 | 3 |
| GET | `/api/admin/sessions` | 현재 접속자 `{items}` (아래 "현재 접속자") | 3 |
| DELETE | `/api/admin/sessions/{userId}` | 강제 접속 종료 (4008) → `204`. 연결도 섬 접속도 없으면 404 `NOT_FOUND` | 3 |
| PUT | `/api/admin/members/{id}/role` | 권한 부여·회수 (회수면 강제 로그아웃) | 3 |

- 회원 상세의 **속한 섬 수(`islandCount`)는 `IslandFacade.countIslandsOf`**로 셉니다 (섬장인 내 섬 포함, 나간 섬 제외). **받은 경고 수(`warningCount`)는 `ChatFacade.countWarnings`**로 셉니다 (회원이 확인했는지와 상관없이 전부). 이메일은 목록·상세에 보여 주지 않습니다.
- 정지·해제는 `suspend` / `unsuspend` 동사 대신 **정지라는 자원을 만들고 지우는** 형태로 둬서, 다른 관리자 API와 모양을 맞췄습니다.
- **현재 접속자**: `{items: [{userId, nickname, islandId, islandName, connected, connectedAt}]}`. 서버 메모리에서 읽으므로 쪽을 나누지 않습니다 (서버 1대, 몇십 명 규모).
  - 대상은 **실시간 연결이 있는 사람**과 **연결은 끊겼지만 아직 섬에 남아 있는 사람**(5초 퇴장 대기)입니다. 뒤의 사람은 `connected: false`, `connectedAt: null`입니다. 멈춘 세션이나 유령 아바타를 찾는 화면이라 둘 다 보여 주고, 화면은 `connected: false`인 줄을 "연결 끊김"으로 따로 표시합니다.
  - `connected`는 연결이 실제로 열려 있는지로 봅니다. 연결 직후 끊긴 연결은 1분 만료 확인이 지울 때까지 세션 매핑에 남지만 `connected: false`(`connectedAt: null`)입니다.
  - `islandId`·`islandName`은 지금 들어가 있는 섬입니다. 연결만 있고 섬에 들어가기 전이면 둘 다 `null`, 섬이 지워졌으면 `islandName`만 `null`입니다.
  - 순서는 연결한 시각이 최근인 사람부터이고, `connected: false`인 사람은 맨 뒤입니다.
  - 좌표·캐릭터·접속 IP는 주지 않습니다. 회원 상태와 역할도 주지 않습니다: 정지하면 접속이 바로 4007로 끊기고, 관리자도 끊을 수 있어 나눌 일이 없습니다. 더 필요하면 `userId`로 회원 상세를 엽니다. 닉네임은 회원 목록과 같게 탈퇴한 회원이면 "탈퇴한 사용자"입니다.
  - 목록은 `WorldFacade.onlineUsers()`로 받고, 닉네임은 관리자 기능이 회원 표에서, 섬 이름은 `IslandFacade.islandNames`로 한 번에 읽습니다.
  - 예:

    ```json
    { "items": [
      { "userId": 7, "nickname": "하루", "islandId": 3, "islandName": "노을섬", "connected": true, "connectedAt": "2026-12-22T01:15:00Z" },
      { "userId": 9, "nickname": "바다", "islandId": null, "islandName": null, "connected": true, "connectedAt": "2026-12-22T01:02:41Z" },
      { "userId": 4, "nickname": "별", "islandId": 3, "islandName": "노을섬", "connected": false, "connectedAt": null }
    ] }
    ```
  - 화면: 관리자 왼쪽 메뉴에 "접속 세션" 칸을 더합니다 (`features/admin/sections.tsx`). 줄마다 [접속 끊기]가 있습니다.
- **강제 접속 종료**: `WorldFacade.isOnline(userId)`로 현재 접속자 목록에 나오는 사람인지 먼저 보고, 아니면 404 `NOT_FOUND`입니다 (이력도 남기지 않음). 있으면 조치 이력(`FORCE_DISCONNECT`, 대상 `USER`, 사유 없음)을 남기고, **커밋된 뒤에** `WorldFacade.disconnect(userId, FORCE_DISCONNECTED)`로 끊습니다 ([커밋 뒤에 실행할 일](../CONVENTIONS.md#after-commit)). 확인과 끊기 사이에 스스로 나갔으면 끊을 것이 없어 아무 일도 없고, 이력은 남습니다. 관리자 자신이나 다른 관리자도 끊을 수 있습니다 (로그인은 그대로라 새로고침하면 다시 들어옴).
  - 목록과 같은 대상으로 확인하므로, 목록에 보이는 사람을 끊으려다 404가 나는 것은 그사이 스스로 나간 경우뿐입니다. 화면은 이 404를 에러로 보이지 않고 "이미 접속이 끊겼어요"를 띄운 뒤 목록을 다시 불러옵니다.
  - 사유는 받지 않습니다 (`DELETE` 그대로). 사유를 꼭 받는 조치(정지, 환불, 재화 지급·회수)는 회원에게 영향이 남지만, 강제 접속 종료는 로그인을 그대로 두는 정리용이라 이력만 남겨도 충분합니다.
