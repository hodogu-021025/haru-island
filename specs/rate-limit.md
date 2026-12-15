# 호출 횟수 제한 공통 기능

> **담당: donggu1121** · 팀장의 설계에서 이 기능 부분을 옮긴 문서입니다. 설계를 바꿔야 하면 팀장과 상의한 뒤 이 파일을 PR로 고칩니다. 코드 규칙은 [CONVENTIONS.md](../CONVENTIONS.md)에 있습니다.

여러 기능이 "누가 일정 시간 안에 몇 번까지"를 Redis로 셉니다. 각자 만들면 여러 벌이 되므로 **donggu1121이 `common`에 하나로 만들고** 나머지는 가져다 씁니다.

## 쓰는 곳

| 쓰는 기능 | 세는 기준 | 한도 (시작값) | 넘으면 |
|---|---|---|---|
| 닉네임 중복 확인, 회원가입, 구글 가입, 로그인, 구글 로그인 시작 (팀장) | IP | API마다 1분에 20회 (따로 셈) | `429 TOO_MANY_REQUESTS` (구글 로그인 시작은 페이지 이동이라 `/login?error=TOO_MANY_REQUESTS`) |
| 로그인 실패 (팀장) | 이메일 + IP | 5회 실패하면 15분 차단. [탈퇴 본인 확인](auth.md#withdrawal)의 비밀번호 실패도 같은 횟수에 더합니다. 비밀번호를 비교하기 전에 시도를 먼저 세므로, 동시에 여러 건을 보내도 비교는 5번까지만 합니다. 성공하면 횟수를 지움 | `429 TOO_MANY_REQUESTS` |
| 초대 링크 조회 (donggu1121) | IP | 1분에 20회 | `429 TOO_MANY_REQUESTS` |
| 닉네임 초대 보내기 (donggu1121) | 사용자 | 1분에 10회. 새 초대를 만들 때만 셉니다 (받는 사람에게 알림이 가는 것만). 같은 사람에게 다시 보내 기존 초대를 돌려받거나 404·409로 거절되면 세지 않습니다 | `429 TOO_MANY_REQUESTS` |
| AI 초안·조회 (DOHYEON0330) | 사용자 | 1분에 5회, 하루 50회 | `429 TOO_MANY_REQUESTS` |
| 신고·문의 작성 (weenybeeny03, Leedong77) | 사용자 | 1시간에 10건 | `429 TOO_MANY_REQUESTS` |
| 재화 충전 주문 만들기 (Leedong77) | 사용자 | 1분에 10회 | `429 TOO_MANY_REQUESTS` |
| 채팅 연속 전송 (weenybeeny03) | 사용자 | 10초에 10회 (대화 속도나 연타로는 안 걸리고 도배는 막는 선) | 연결은 유지하고 `/user/queue/errors`로 `TOO_MANY_REQUESTS` |
| 섬 입장 메시지 (kpj9218) | 사용자 | 10초에 10회 (연결마다 한 번, 스냅샷을 못 받으면 3초마다 다시 보내는 정상 프론트는 안 걸림) | 연결은 유지하고 `/user/queue/errors`로 `TOO_MANY_REQUESTS` ([world.md](world.md)) |
| 일정 만들기, 여행 만들기, 여행 장소 담기 (fhxjzk) | 사용자 | 일정 1분에 30회, 여행 1분에 10회, 장소 1분에 30회 (따로 셈). 실제로 만들 수 있을 때만 셉니다 (섬원이 아니거나 입력이 틀리거나 100곳이 차서 거절되면 세지 않음). 고치기·지우기·순서 바꾸기는 세지 않습니다 | `429 TOO_MANY_REQUESTS` |

한도는 시작값이고, 숫자는 설정(`app.*`)으로 빼서 코드를 고치지 않고 바꿀 수 있게 합니다.

## 만들 것
- `common`에 "키, 한도, 기간"을 받아 **넘었는지 알려 주는 클래스 하나**(`RateLimiter`). 넘으면 `BusinessException(CommonErrorCode.TOO_MANY_REQUESTS)`를 던지는 메서드도 함께 둡니다.
- Redis의 `INCR`로 세고, **처음 셀 때만** 만료 시간(TTL)을 겁니다. 세는 것과 TTL을 거는 것 사이에 서버가 죽으면 키가 영원히 남으므로, 두 동작은 Lua 스크립트 하나로 묶습니다.
- **Redis에 문제가 생기면 막지 않고 통과시킵니다** (2026-12-03 결정). 위 표의 사용자·IP 단위 호출 제한과 로그인 실패 차단이 대상입니다. 호출 제한은 보조 방어선이라, Redis 장애로 가입·로그인 같은 정상 요청까지 막히면 안 되기 때문입니다. 통과시킬 때는 WARN 로그를 남깁니다. Redis와 연결이 끊긴 동안에는 기다리지 않고 바로 통과시킵니다 (응답이 없을 때는 2초까지 기다림). 로그인 실패 차단도 함께 풀리므로 Redis 장애 중에는 비밀번호 대입을 막지 못한다는 점을 알고 씁니다.
  - **예외: AI 서버 전체 하루 한도(`ai:calls:{yyyyMMdd}`)는 Redis 장애 때 막아야 하므로 `RateLimiter`로 만들지 않습니다.** 이유와 동작은 [ai.md](ai.md#ai-usage)에 있습니다.
- 모든 키에 TTL이 있어야 합니다. 운영 Redis는 메모리가 차면 오래된 키를 지우지 않고 쓰기를 실패시키도록(`noeviction`) 설정돼 있습니다.
- 하루 단위 한도의 날짜는 `AppTime.today()`(한국 날짜)로 만듭니다.
- 사용자 IP를 꺼내는 코드는 아래 규칙대로 한 곳(`ClientIpResolver`)에 둡니다.
- 테스트는 실제 Redis로 확인합니다 (`@IntegrationTest`): 한도까지는 통과하고 다음 요청은 막히는지, 기간이 지나면 다시 되는지(`MutableClock`이 아니라 Redis TTL이라 짧은 기간으로 확인), 동시에 여러 요청이 와도 한도를 넘지 않는지. 로그인 실패는 동시에 보낸 요청 중 비밀번호를 비교하는 것이 한도 이하인지.

## 사용자 IP 판별

<a id="client-ip"></a>
배포 환경에서는 모든 요청이 CloudFront를 거쳐 들어오므로, `request.getRemoteAddr()`는 사용자 IP가 아니라 **CloudFront 서버의 IP**입니다. 이 값으로 제한하면 여러 사용자가 같은 IP로 묶여 함께 429를 받습니다. `X-Forwarded-For`의 첫 값은 사용자가 마음대로 넣을 수 있어서 쓰지 않습니다.
- CloudFront 원본 요청 정책에 **`CloudFront-Viewer-Address`** 헤더를 추가하고, 이 헤더의 IP를 호출 제한 키로 씁니다.
- 헤더 값은 `IP:포트` 형식입니다 (예: `203.0.113.7:46532`, IPv6는 `2001:db8::1:46532`). **헤더 값을 그대로 키로 쓰면 안 됩니다.** 포트는 요청마다 바뀌므로 같은 사람이 매번 다른 키가 되어 호출 제한이 전혀 걸리지 않습니다. **마지막 `:` 앞부분만** 잘라 IP로 쓰고(IPv6에도 `:`가 들어 있어 첫 `:`에서 자르면 안 됨), 앞뒤에 `[]`가 있으면 벗겨 냅니다. 잘라 낸 값이 IP 형식이 아니면 `getRemoteAddr()`를 씁니다.
- 이 헤더는 **원본 비밀 헤더 검사를 통과한 요청에서만** 믿습니다. 로컬(Vite proxy)처럼 헤더가 없으면 `getRemoteAddr()`를 씁니다.
- <a id="origin-secret"></a>**원본 비밀 헤더 검사** (`common`의 `OriginSecretFilter`, 배포 인프라 담당):
  - CloudFront 원본 설정에 사용자 지정 헤더 **`X-Origin-Secret: <비밀값>`**을 붙입니다. 비밀값은 EC2 `.env`의 `ORIGIN_SECRET`(32자 이상, `openssl rand -base64 48`)과 같게 두고 저장소에는 올리지 않습니다.
  - 필터가 이 헤더를 비밀값과 상수 시간으로 비교해(두 값을 SHA-256으로 바꾼 뒤 `MessageDigest.isEqual`, 길이도 드러나지 않게), 맞으면 요청 속성 `ClientIpResolver.TRUSTED_PROXY_ATTRIBUTE`를 넣습니다. `ClientIpResolver`는 이 속성이 있을 때만 `CloudFront-Viewer-Address`를 씁니다.
  - **헤더가 없거나 틀리면 `403 ACCESS_DENIED`로 막고 WARN 로그를 남깁니다** (헤더 값은 찍지 않음). EC2 보안 그룹을 CloudFront 전용으로 막아도 다른 사람이 만든 CloudFront로는 들어올 수 있어서, 그런 요청이 `CloudFront-Viewer-Address`를 꾸며 남의 IP로 세게 하지 못하게 하기 위해서입니다. 모든 경로(`/actuator/health` 포함)에 걸리므로 배포 후 상태 확인도 EC2 안에서 이 헤더를 붙여 부릅니다.
  - Spring Security보다 먼저(요청 ID 필터 바로 다음) 돕니다.
  - 비밀값이 비어 있으면 검사하지 않고 속성도 넣지 않습니다 (로컬, 테스트). **운영(`prod`)은 `ORIGIN_SECRET`이 빠지거나 형식이 틀리면 서버가 뜨지 않습니다.** 검사 없이 뜨면 모든 사용자가 CloudFront IP 하나로 세어져 함께 429를 받고, 로그인 실패 차단(이메일+IP)이 사실상 이메일만 보게 되어 남이 일부러 틀려 다른 사람의 계정을 잠글 수 있기 때문입니다.
- IP를 꺼내는 코드는 한 곳(예: `ClientIpResolver`)에 두고 호출 제한과 로그인 실패 제한이 같이 씁니다.
