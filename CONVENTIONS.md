# 공통 코드 규칙과 역할 분담

7명이 같은 모양으로 코드를 쓰고, 서로 기다리지 않고 개발하기 위한 규칙입니다. 브랜치·PR·커밋 규칙은 [CONTRIBUTING.md](CONTRIBUTING.md), 실행 방법은 [README.md](README.md)에 있습니다.

- 이 문서의 규칙을 바꾸려면 PR로 고치고, 팀장(hodogu-021025)의 승인을 받습니다.
- 규칙과 다르게 짜야 할 이유가 생기면 혼자 정하지 말고 PR이나 팀 채팅에서 먼저 이야기합니다.
- API 명세는 각 담당이 만들면서 Swagger(로컬 `http://localhost:8080/swagger-ui.html`)로 공유합니다. 다른 담당이 쓸 API는 구현보다 **명세(경로, 요청·응답 모양)를 먼저** 올려 둡니다.

## 목차
1. [역할 분담](#roles)
2. [공통 코드 규칙](#code-rules)
3. [에러 응답 형식](#error-format)
4. [커밋 뒤에 실행할 일](#after-commit)

<a id="roles"></a>
## 역할 분담

7명이 기능별로 나눠 맡습니다. 실제 이름과 이니셜은 [CONTRIBUTING.md](CONTRIBUTING.md)의 기능 담당 표에 적습니다.

| 담당 | 맡는 일 | 시작 시점 |
|---|---|---|
| **팀장** | **로그인 전체**(가입, 로그인, 재발급, 구글 로그인·연결, 내 정보·설정, 탈퇴, 정지·강제 로그아웃의 토큰 처리)<br>**3D 장면**(지형, 카메라, 충돌, 센서, 모바일 조이스틱, 섬지기 모델과 산책, 에셋)<br>**3D에서 각 기능으로 이어지는 연동과 화면 배치**([아래](#integration))<br>**배포 인프라**(배포: AWS 구성, Dockerfile, 배포 워크플로, 배포 후 확인·되돌리기, 원본 비밀 헤더 필터, CloudFront Function, 요금 알림) | 1단계: 로그인, 3D 기본 장면, 첫 배포 |
| **A** | **섬과 멤버**(내 섬 생성, 닉네임·링크 초대, 초대 링크 화면, 나가기·내보내기, 섬 테마 적용 API, `IslandFacade.requireMember`)<br>**호출 횟수 제한 공통 기능**(사용자 IP 판별 포함. 로그인·초대 링크·AI·신고·문의·채팅이 함께 씀) | 1단계: 호출 제한, 섬 생성 메서드, 멤버 확인<br>2단계: 초대·나가기 |
| **B** | **실시간 동기화**(STOMP 설정, 세션 규칙, 섬 입장·접속자·좌표 동기화, 접속자 스토어, 알림 채널, 프론트 STOMP 클라이언트, 오늘 접속자 수)<br>→ **음성·화상**(4단계) | 2단계 → 4단계 |
| **C** | **채팅**(전체·근접 말풍선·귓속말, 기록 조회, 금칙어, 연속 전송 제한, 채팅창·말풍선 훅)<br>**신고·경고**(신고 화면, 관리자 신고 처리, 경고 배너, 경고 3회면 7일 정지)<br>**채팅 관리**(메시지 가리기, 금칙어 관리) | 2단계 |
| **D** | **캘린더**(일정 CRUD, 권한, 실시간 갱신, 캘린더 모달)<br>**하루 기록**<br>**여행 계획**(카카오맵) | 3단계, 여행 계획은 3단계 뒤 |
| **E** | **AI 섬지기**(음성 인식, AI 창, 초안·조회 API, 호출 기록, AI 사용량 화면)<br>**관리자 기본**(`/admin` 화면 틀, 대시보드, 회원 검색·정지·해제, 조치 이력) | AI: 1단계부터 일정 API 없이 시작 가능<br>관리자: 1단계 인증 뒤 |
| **F** | **결제와 상점**(지갑, 토스 충전, 아이템·테마 구매, 환불, 상점 화면, 결제·재화 관리 화면)<br>**문의·공지**(사용자 화면과 관리자 화면) | 1단계: 지갑 테이블과 지갑 만들기 메서드(가장 먼저)<br>그 뒤: 상점·문의·공지 병행 |

### 담당끼리 맞물리는 곳
먼저 약속해 둬야 다른 사람을 기다리지 않습니다. 주는 쪽은 자기 기능의 공개 클래스(백엔드 `XxxFacade`, 프론트 `index.ts`)로 내보냅니다 ([공통 코드 규칙](#code-rules)).

| 맞물리는 곳 | 주는 쪽 | 받는 쪽 |
|---|---|---|
| 회원가입 때 내 섬·지갑 만들기 | A(`IslandFacade`), F(`ShopFacade.createWallet`) | 팀장(로그인) |
| 섬 멤버 확인 | A(`IslandFacade.requireMember`) | B, C, D, E |
| STOMP 연결 인증 | B, 팀장 함께 (CONNECT 때 Access Token 검증) | 모두 |
| 정지 | E(관리자 정지 API) → 팀장(남은 토큰 막기) | C(신고 처리에서 정지 고르기) |
| 관리자 화면 틀 | E | C(신고·채팅 관리), F(결제·재화, 문의·공지) |
| 대시보드 숫자 | A(섬 수), B(오늘 접속자), C(미처리 신고), F(미처리 문의), E(AI 호출) | E(대시보드) |
| 섬 테마 | F(구매) → A(적용 API) | 팀장(3D에 색 입히기) |
| 탈퇴 때 지우기 | A(내 섬), F(지갑·아이템), D(하루 기록) | 팀장(탈퇴) |
| 호출 횟수 제한 | A | 팀장(로그인·가입), A(초대 링크), C(채팅·신고), E(AI), F(문의) |

<a id="integration"></a>
### 3D 연동 지점 (팀장)
기능 담당은 자기 폴더 안에서 화면과 API만 만들고, 3D 화면에 붙이는 일은 팀장이 합니다. 그래서 기능 담당은 3D 코드를 몰라도 됩니다. 3D에 붙기 전에는 각자 화면을 임시 주소(예: `/dev/calendar`)에서 띄워 보며 개발합니다.

| 3D 쪽 (팀장) | 이어지는 기능 | 그 담당이 내보낼 것 |
|---|---|---|
| 게시판 센서, 화면 구석 바로가기 버튼 | 캘린더 (D) | 캘린더 모달 컴포넌트 (열림 여부와 닫기만 받음). 여행 탭이 열리면 3D를 멈추라고 알려 주기  |
| 섬지기 NPC 센서, AI 버튼 | AI 섬지기 (E) | AI 창 컴포넌트 |
| 아바타 머리 위 말풍선·이름표, 화면 아래 채팅창 자리 | 채팅 (C) | 아바타별 최근 메시지를 읽는 훅, 채팅창 컴포넌트 |
| 내 아바타 좌표 보내기, 다른 아바타 그리기 | 실시간 동기화 (B) | 접속자 목록·좌표 스토어, 좌표를 보내는 함수 |
| 섬 테마 색 입히기 | 섬 (A) | 섬 입장 때 받은 테마 이름 |
| 텐트·회의실 센서, 가까운 사람 거리 계산 (4단계) | 음성·화상 (B) | 존에 들어가고 나오는 함수 (거리 계산은 좌표를 읽기만 함) |
| 상점·설정·알림 버튼 자리 | 상점(F), 로그인(팀장), 알림(B) | 각 화면 컴포넌트 |

- **좌표 스토어의 쓰고 읽는 쪽을 나눕니다.** 다른 사람들의 좌표는 B만 쓰고 팀장은 읽기만 합니다. 내 좌표는 팀장만 쓰고 B는 읽어서 보내기만 합니다. 2단계를 시작하기 전에 둘이 스토어 모양을 먼저 정합니다.
- 화면 위에 뜨는 버튼과 창의 배치(어디에 무엇이 뜨는지), 모바일 상호작용 버튼도 팀장 몫입니다.

### 나중에 정할 것
- **관리자 3순위**: 맞닿은 사람에게 붙입니다. 섬 조회는 A, 접속 세션·강제 종료는 B, 권한 부여·회수는 E와 팀장. 이용약관·전체 알림·에러 로그·탈퇴 분석은 여유가 있을 때 정합니다.
- **통합 테스트와 발표 준비**: 모두 함께 합니다.

---

<a id="code-rules"></a>
## 공통 코드 규칙

7명이 각자 짜기 시작하면 나중에 맞추기 어려운 규칙이라, 코드를 쓰기 전에 정해 둡니다.

**패키지**
- 기본 패키지는 **`com.haruisland`**입니다. 그 아래를 기능별로 나누고, **백엔드 패키지와 프론트 폴더(`src/features`)는 같은 이름**을 씁니다.

| 이름 | 백엔드 | 프론트 |
|---|---|---|
| `auth` | 가입, 로그인, 토큰, 내 정보, 탈퇴 | 로그인·가입·설정 화면, Access Token 보관 |
| `island` | 섬, 멤버, 초대, 섬 테마 적용 | 섬 관리·초대 화면 |
| `world` | 섬 입장·퇴장, 좌표 (WebSocket) | 3D 장면, 아바타, 이동, 조이스틱, 섬지기 모델 |
| `calendar` | 일정, 여행 계획 | 캘린더 모달, 여행 탭과 카카오맵 |
| `chat` | 채팅, 근접 말풍선, 귓속말 | 채팅창, 말풍선 |
| `media` | LiveKit 토큰, 방에서 내보내기 | 근접 음성·화상 |
| `ai` | 일정 초안, 일정 조회, 호출 기록 | AI 창, 음성 인식 |
| `shop` | 토스 충전, 지갑, 아이템·테마 구매 | 상점, 결제 화면 |
| `record` | 하루 기록 | 하루 기록 입력·표시 |
| `admin` | 관리자 API, 그리고 신고·문의·공지·경고의 사용자 쪽 API (`/api/reports`, `/api/inquiries`, `/api/notices`, `/api/me/warnings`) | `/admin` 화면, 신고·문의·공지 화면 |

- 여러 기능이 같이 쓰는 것(에러 응답, 시간, 설정, 요청 ID)은 백엔드 `common`, 프론트 `src/shared`에 둡니다.
- **다른 기능의 내부 클래스를 직접 쓰지 않습니다** (모듈러 모놀리스: 나중에 기능을 서비스로 떼어내기 쉽게). 다른 기능이 필요하면 아래 방법으로만 부릅니다.
  - 기능마다 패키지 바로 아래에 **공개 클래스 하나**(`IslandFacade`, `ShopFacade`, `CalendarFacade` 등)를 두고, 다른 기능은 이것과 이것이 주고받는 record·이벤트만 씁니다. 하위 패키지(`controller`, `service`, `domain`, `repository`, `dto`)는 그 기능 안에서만 씁니다.
  - 예: 가입할 때 `ShopFacade.createWallet(userId)`, 테마를 적용할 때 `ShopFacade.ownsItem(userId, itemId)`, AI 일정 조회는 `CalendarFacade.findSchedules(islandId, from, to)`.
  - **섬 멤버 확인은 `IslandFacade.requireMember(islandId, userId)` 하나로만** 합니다. 일정·채팅·AI·LiveKit이 각자 멤버 테이블을 조회하지 않습니다. 확인 방법이 여러 벌이면 한 곳만 빠뜨려도 남의 섬이 열립니다.
  - 다른 기능의 엔티티는 **읽기용 연관 관계로만** 참조할 수 있습니다 (예: 일정의 작성자 `@ManyToOne User`). 그 엔티티의 값을 바꾸거나 그 기능의 repository를 직접 부르지 않습니다.
  - 뼈대를 만들 때 이 규칙을 ArchUnit 테스트로 자동 검사하는 것을 검토합니다 (다른 기능의 하위 패키지를 import하면 실패).

**ID**
- 테이블 기본 키는 **`BIGINT` 자동 증가**입니다. Flyway SQL은 `id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY`, 엔티티는 `Long` + `@GeneratedValue(strategy = GenerationType.IDENTITY)`.
- 번호가 드러나도 괜찮습니다. 남의 섬·일정에 접근할 수 있는지는 번호가 아니라 서버의 권한 확인으로 막습니다.
- 추측할 수 없어야 하는 값(초대 토큰, 주문 ID, Refresh Token, 티켓 ID)은 지금처럼 **ID와 따로** 무작위 값을 만듭니다.

**시간**
| 종류 | DB | 자바 | API (JSON) |
|---|---|---|---|
| 시각 (일정 시작·끝, 결제·정지 시각, 만든·고친 시각) | `timestamptz` | `Instant` | ISO 8601, UTC: `"2026-12-03T10:00:00Z"` |
| 날짜만 (종일 일정, 하루 기록 날짜) | `date` | `LocalDate` | `"2026-12-03"` |

- 서버는 시각을 **UTC(`Z`)로** 보내고, 프론트는 **브라우저 현지 시간**으로 보여 줍니다 (FullCalendar 기본값. 한국에서 쓰면 한국 시간이고, 시간대 플러그인이 필요 없음). 서버가 받는 시각은 **시간대가 붙은 값만** 받고, `"2026-12-03T19:00:00"`처럼 시간대가 없으면 `400 INVALID_INPUT`입니다.
- EC2·RDS·컨테이너의 기본 시간대는 UTC라서, 시간대 없는 `LocalDateTime`을 쓰면 9시간 밀립니다. 그래서 시각에는 `LocalDateTime`을 쓰지 않습니다.
- "오늘", "이번 주", 하루 기록의 날짜처럼 **한국 날짜가 필요한 계산만** `Asia/Seoul`로 합니다. 현재 시각과 오늘 날짜는 `common`의 **`AppTime`**에서만 꺼냅니다. `LocalDate.now()`·`Instant.now()`를 곳곳에서 직접 부르지 않습니다.
  - `Clock` 빈은 `Clock.systemUTC()`로 하나만 등록하고, `AppTime`이 그 빈을 받아 `now()`(`Instant`)와 `today()`(`LocalDate.now(clock.withZone(ZoneId.of("Asia/Seoul")))`, 한국 날짜)를 제공합니다. 서비스는 `Clock`이 아니라 `AppTime`을 주입받습니다.
  - UTC `Clock`으로 `LocalDate.now(clock)`를 부르면 **UTC 날짜**가 나와서, 한국 시간 오전 0~9시에는 하루 전 날짜가 됩니다. 시간대 변환을 각자 하다 실수하지 않게 `today()` 한 곳에 모읍니다.
  - 테스트에서는 `Clock.fixed(...)`만 바꾸면 "한국 시간 자정 직전", "월요일" 같은 경우를 확인할 수 있습니다.
  - `now()`는 **마이크로초까지만** 돌려줍니다 (`truncatedTo(ChronoUnit.MICROS)`). PostgreSQL이 마이크로초까지만 저장해서, 자르지 않으면 저장하기 전 값과 다시 읽은 값이 달라 테스트가 깨집니다.
  - 한국 날짜를 시각 범위로 바꾸는 것(예: "오늘 0시~내일 0시")도 `AppTime`의 메서드(`startOfDay(LocalDate)`)로 합니다.
- **한국 날짜가 들어가는 곳은 모두 `AppTime.today()`를 씁니다**: Redis 날짜 키(`dau:{yyyyMMdd}`, `ai:calls:{yyyyMMdd}`), 하루 호출 제한, 하루 기록의 "오늘".
- **정해진 시각에 도는 작업은 `@Scheduled(cron = "...", zone = "Asia/Seoul")`처럼 시간대를 꼭 적습니다.** 컨테이너 시간대가 UTC라서, 적지 않으면 "매일 새벽 4시" 작업이 한국 시간 오후 1시에 돕니다.
- `spring.jpa.properties.hibernate.jdbc.time_zone: UTC`를 공통 설정에 둡니다. 서버 PC의 시간대 설정에 따라 저장 값이 달라지지 않게 합니다.
- 프론트에서 **날짜 문자열을 `toISOString()`으로 만들지 않습니다.** UTC 날짜가 나와서 한국 시간 오전 9시 전에는 전날이 됩니다. 종일 일정·하루 기록의 날짜는 FullCalendar가 주는 `startStr`이나 현지 날짜 기준 함수(`src/shared`의 `toDateString(date)`)로 만듭니다. 시각을 보낼 때는 `toISOString()`을 써도 됩니다.
- **종일 일정은 날짜로 저장합니다.** 시각으로 저장하면 시간대에 따라 하루 앞뒤로 밀려 보입니다. 끝 날짜는 FullCalendar와 같이 **포함하지 않습니다** (12월 3일 하루짜리는 `startDate=2026-12-03`, `endDate=2026-12-04`).

**코드 스타일**
- 백엔드는 **Spotless + palantir-java-format**(4칸 들여쓰기)으로 자동 정렬합니다. 커밋 전에 `./gradlew spotlessApply`를 돌리고, CI에서 `spotlessCheck`가 실패하면 PR을 머지하지 않습니다. 모양은 도구에 맡기고 리뷰에서는 다루지 않습니다.
- 프론트는 ESLint + Prettier입니다.

**DB 마이그레이션 (Flyway)**
- 파일 이름은 **날짜·시각 버전**으로 씁니다: `V{yyyyMMdd_HHmmss}__{할 일}.sql`, 초까지 씁니다 (예: `V20261203_153012__create_wallets.sql`). 일련번호(`V3__`)는 두 사람이 동시에 같은 번호를 만들기 쉬워서 쓰지 않습니다.
- **이미 `dev`에 머지된 파일은 고치지 않습니다.** 고치면 체크섬이 달라져 이미 적용한 DB에서 앱이 뜨지 않습니다. 바꿀 것이 있으면 새 파일을 만듭니다.
- 늦게 머지된 PR의 파일 시각이 `dev`에 이미 있는 파일보다 이르면, 이미 적용된 DB에서는 Flyway가 그 파일을 순서가 어긋났다고 보고 앱이 뜨지 않습니다. 새 DB로 도는 테스트로는 잡히지 않으므로, **CI에 "PR에서 새로 추가한 마이그레이션의 버전이 `dev`의 가장 큰 버전보다 큰지" 확인하는 단계**를 둡니다. 실패하면 파일 이름의 시각만 지금으로 바꿔 다시 올립니다.
  - 스크립트는 먼저 새 파일 이름이 `^V\d{8}_\d{6}__[a-z0-9_]+\.sql$` 형식인지 확인합니다 (자리수가 다르면 비교가 틀어지므로 형식이 다르면 실패).
  - 버전은 `V`와 `__` 사이를 꺼내 `_`를 지운 **정수**(`20261203153012`)로 비교합니다. 파일 이름을 문자열로 비교하지 않습니다.
- 위 CI 확인에는 빈틈이 있습니다. PR B가 CI를 통과한 뒤 버전이 더 늦은 PR A가 먼저 머지되면, B는 다시 검사받지 않고 순서가 뒤집힌 채 머지됩니다. 그래서 **`spring.flyway.out-of-order: true`**를 공통 설정에 켜서, 순서가 뒤집혀도 Flyway가 빠진 파일을 적용하고 앱이 뜨게 합니다. CI 확인은 순서를 되도록 맞추는 보조 수단입니다.
- **모든 프로필에서 `ddl-auto`는 `validate`**입니다. 로컬에서도 `update`·`create`를 쓰지 않고 테이블은 Flyway로만 만듭니다. 로컬에서만 자동 생성을 켜면 마이그레이션 파일 없이 PR이 올라옵니다.
- 로컬 DB가 꼬이면(머지 전에 파일 이름을 바꿨거나 브랜치를 오가다 적용 기록이 어긋남) `docker compose down -v`로 지우고 다시 띄웁니다. 로컬 DB에는 지켜야 할 데이터를 두지 않습니다.
- **서비스가 돌아가는 데 필요한 기준 데이터**(재화 패키지, 테마 아이템, 기본 금칙어)는 Flyway 파일로 넣습니다. 개발용 가짜 데이터(테스트 회원, 샘플 일정)는 마이그레이션에 넣지 않습니다.
- **마이그레이션은 바로 전 버전 코드가 그대로 돌아갈 수 있게 씁니다.** 배포가 실패하면 앱만 이전 버전으로 되돌리고 DB는 그대로 두기 때문입니다 (배포 후 확인).
  - 테이블·컬럼을 **추가**하는 것은 괜찮습니다. 새 컬럼은 `NULL`을 허용하거나 `DEFAULT`를 줍니다 (`NOT NULL`만 붙이면 이전 버전의 INSERT가 실패).
  - 컬럼·테이블을 **지우거나 이름을 바꾸는 것**은 두 번에 나눕니다. 먼저 그 컬럼을 쓰지 않는 코드를 배포하고, 다음 배포에서 지웁니다.
  - `spring.flyway.ignore-migration-patterns: "*:future,*:missing"`을 둡니다. 이전 버전 이미지에는 새 마이그레이션 파일이 없어서, 이 설정이 없으면 Flyway가 "적용 기록은 있는데 파일이 없다"며 이전 버전도 뜨지 않습니다.
- Flyway 10부터 PostgreSQL 지원이 따로 떨어져 있어서 `flyway-database-postgresql` 의존성을 함께 넣습니다.
- 부분 unique 인덱스와 `CHECK` 제약은 JPA 애노테이션으로 만들 수 없으므로 SQL에 직접 씁니다 (예: `CREATE UNIQUE INDEX ... WHERE status = 'PENDING'`). `ddl-auto=validate`는 인덱스를 확인하지 않으므로 Testcontainers 통합 테스트로 확인합니다. 제약 이름은 `uk_`(unique), `ck_`(check), `fk_`(외래 키), `idx_`(인덱스) + 테이블 + 컬럼으로 붙여서(예: `uk_user_items_user_item`), 제약 위반 예외에서 어떤 규칙에 걸렸는지 알 수 있게 합니다.

**엔티티와 요청·응답**
- **enum은 이름(문자열)으로 저장합니다**: `@Enumerated(EnumType.STRING)`, DB 컬럼은 `varchar`. 기본값(`ORDINAL`, 순서 번호)은 값 하나를 중간에 끼우기만 해도 기존 데이터의 뜻이 바뀝니다. PostgreSQL의 enum 타입은 값 추가가 번거로워 쓰지 않습니다.
- **엔티티를 API 응답으로 바로 내보내지 않습니다.** 요청·응답은 Java `record`로 만들고 이름은 `XxxRequest`, `XxxResponse`로 맞춥니다. 엔티티를 그대로 내보내면 비밀번호 해시 같은 필드가 새거나, 연관 관계를 따라 끝없이 직렬화됩니다.
- `spring.jpa.open-in-view=false`로 둡니다. 컨트롤러·JSON 변환 중에 몰래 쿼리가 나가지 않게 하고, 필요한 데이터는 서비스 안에서 다 꺼내 응답 record로 바꿉니다.
- `@ManyToOne`, `@OneToOne`은 모두 **`fetch = FetchType.LAZY`**로 둡니다 (JPA 기본은 즉시 로딩). 목록 화면처럼 연관 데이터가 함께 필요하면 fetch join이나 `@EntityGraph`로 한 번에 꺼내서, 행마다 쿼리가 하나씩 더 나가는 N+1을 막습니다. `@OneToMany` 컬렉션은 꼭 필요할 때만 둡니다.
- 안전망으로 공통 `application.yml`에 `spring.jpa.properties.hibernate.default_batch_fetch_size: 100`을 켭니다. 응답 record로 바꾸다가 연관 엔티티(`schedule.getAuthor().getNickname()`)를 건드려도, 행마다 쿼리가 나가는 대신 `IN` 쿼리로 묶여 나갑니다. 운영에서도 같은 효과가 필요하므로 프로필별이 아니라 공통 설정에 둡니다. 다만 안전망일 뿐이라 목록 조회는 계속 fetch join·`@EntityGraph`로 짭니다.
- `local` 프로필에서는 SQL 로그를 켜서, 화면 하나에 쿼리가 몇 번 나가는지 개발하면서 확인합니다.
- **Lombok은 범위를 정해서 씁니다.** 쓰는 것: `@Getter`, `@RequiredArgsConstructor`, `@NoArgsConstructor(access = AccessLevel.PROTECTED)`(엔티티), `@Builder`(생성자에만), `@Slf4j`. 쓰지 않는 것: `@Setter`, `@Data`, `@AllArgsConstructor`, 엔티티의 `@ToString`·`@EqualsAndHashCode`. 엔티티 값은 `changeTitle(...)`처럼 뜻이 있는 메서드로만 바꿉니다. 요청·응답 record에는 Lombok이 필요 없습니다.
- **만든·고친 시각은 공통 부모 엔티티로 처리합니다.** `common`의 `BaseTimeEntity`(`created_at`, `updated_at`, 둘 다 `Instant`)를 상속하고, JPA Auditing(`@CreatedDate`, `@LastModifiedDate`)이 채웁니다. Auditing이 쓰는 시각도 `AppTime.now()`에서 오도록 `DateTimeProvider`를 연결합니다. 엔티티마다 직접 `Instant.now()`를 넣지 않습니다.
- 재화·금액은 정수(`long`, DB `bigint`)만 씁니다.
- 기본은 실제 삭제입니다. 남겨야 하는 경우(탈퇴 회원 익명화, 나간 섬원의 일정)는 각 설계에 적힌 대로만 합니다.

**로그인 사용자와 권한**
- JWT 필터가 인증 객체에 `AuthUser(userId, role)`를 넣고, 컨트롤러는 **`@AuthenticationPrincipal AuthUser user`**로 받습니다.
- `AuthUser`는 모든 기능의 컨트롤러가 쓰므로 `auth`가 아니라 **`common`에 둡니다** (`auth` 안에 두면 다른 기능이 `auth`의 내부 클래스를 쓰게 됨). 테스트에서는 `common`의 `@WithAuthUser(userId = 1, role = Role.USER)`로 로그인한 요청을 만듭니다. Spring의 `@WithMockUser`는 `AuthUser`가 아닌 다른 객체를 넣어서 `@AuthenticationPrincipal AuthUser`가 `null`이 됩니다.
- **내 `userId`는 요청 본문·경로·쿼리에서 받지 않습니다.** 사용자가 고칠 수 있는 값이라, 받으면 남의 계정으로 행동할 수 있습니다. 경로의 `userId`는 "대상"(예: 내보낼 섬원)일 때만 쓰고, 그때도 권한을 서버가 확인합니다.
- WebSocket에서는 CONNECT 때 넣은 `Principal`에서 같은 `userId`를 꺼냅니다.

**트랜잭션**
- `@Transactional`은 **서비스 계층에만** 둡니다. 조회만 하는 메서드는 `@Transactional(readOnly = true)`.
- **외부 호출(토스, Gemini, LiveKit)은 트랜잭션 밖에서** 합니다. 응답을 기다리는 몇 초 동안 DB 연결을 붙잡으면, 연결 풀(기본 10개)이 금방 바닥나 다른 요청까지 멈춥니다. 외부 호출 → 결과를 짧은 트랜잭션으로 저장하는 순서로 짭니다.
- **돈이나 재화가 걸린 외부 호출은 우리 쪽 상태를 먼저 "처리 중"으로 커밋한 뒤에** 부릅니다. 확인 → 외부 호출 → 반영 순서로 짜면, 외부 응답을 기다리는 사이에 상태가 바뀔 수 있습니다. 환불이 그 예입니다: 재화를 먼저 회수해 커밋하고 → 토스 취소 → 실패하면 되돌립니다.
- 커밋된 뒤에만 해야 하는 일(WebSocket 끊기, LiveKit 내보내기, Redis 정리)은 [커밋 뒤 실행 규칙](#after-commit)을 따릅니다.
- 같은 클래스 안에서 `this.메서드()`로 부르면 `@Transactional`이 적용되지 않습니다. 트랜잭션 경계가 다르면 다른 빈으로 나눕니다.

**이름**
| 대상 | 규칙 | 예 |
|---|---|---|
| API 경로 | `/api/`로 시작, kebab-case, 버전(`/v1`)은 붙이지 않음. 여러 개인 것은 복수형, 하나뿐인 것은 단수, 조회·생성·수정·삭제로 표현하기 어려운 동작은 동사 | `/api/islands/{islandId}/schedules`, `/api/islands/{islandId}/theme`, `/api/me`, `/api/admin/payments/{id}/refund` |
| 경로·쿼리 변수 | camelCase. 기간은 `from`·`to`에 **날짜**를 넣고 `to`는 포함하지 않음 | `{islandId}`, `?before=&size=`, `?from=2026-12-01&to=2027-01-01` |
| enum 값, WebSocket 메시지 `type` | UPPER_SNAKE_CASE | `"status": "PENDING"`, `"type": "MESSAGE"` |
| JSON 필드 | camelCase | `startAt`, `islandId` |
| DB 테이블·컬럼 | snake_case, 테이블은 복수형 (셀 수 없는 것만 단수: `currency_ledger`) | `island_invites.created_at` |
| 환경변수 | UPPER_SNAKE_CASE | `GEMINI_API_KEY` |

**성공 응답**
- **데이터를 감싸지 않고 그대로** 줍니다 (`{ data: ... }` 같은 겉 포장을 두지 않음). 성공했는지는 HTTP 상태로 판단합니다.

| 경우 | 상태 | 본문 |
|---|---|---|
| 조회, 수정 | `200` | 결과 객체 |
| 생성 | `201` | 만든 것 (id 포함). 프론트가 다시 조회하지 않아도 되게 함 |
| 삭제처럼 돌려줄 것이 없음 | `204` | 없음 |

- **목록은 배열을 그대로 주지 않고 `{ "items": [...] }`로** 줍니다. 나중에 `hasMore` 같은 값을 덧붙여도 프론트 코드가 깨지지 않습니다.
- 값이 없는 필드는 빼지 않고 `null`로 줍니다. 프론트 타입이 "있을 수도 없을 수도"가 아니라 "`null`일 수 있음"으로 분명해집니다.
- 에러 응답은 에러 응답 형식을 따릅니다.

**예외와 입력 검증**
- 기능마다 에러 코드 enum(예: `IslandErrorCode`)을 두고, 모두 `common`의 `ErrorCode` 인터페이스(HTTP 상태, 코드, 기본 메시지)를 구현합니다. 서비스는 `throw new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER)`처럼 던집니다.
- 응답 변환은 `common`의 `@RestControllerAdvice` 한 곳에서 하고(에러 응답 형식), **컨트롤러에서 try/catch로 에러 응답을 만들지 않습니다.**
- 형식 검사(빈 값, 길이, 범위)는 요청 record에 Bean Validation(`@NotBlank`, `@Size` 등)을 붙이고 컨트롤러에서 `@Valid`로 검사합니다. 실패하면 `400 INVALID_INPUT` + `fieldErrors`. 권한·중복 같은 규칙은 서비스에서, 마지막 방어선은 DB 제약입니다.
- 공통 `@RestControllerAdvice`는 우리 예외 말고 아래도 같은 형식으로 바꿉니다. 빠뜨리면 Spring 기본 에러 모양이 그대로 나가 프론트가 `code`를 읽지 못합니다.

| 상황 | 응답 |
|---|---|
| JSON 형식 오류, 시간대 없는 시각, 타입이 안 맞는 값, 빠진 파라미터 | `400 INVALID_INPUT` |
| 없는 경로, 지원하지 않는 메서드 (**로그인한 요청일 때**. 로그인하지 않았으면 보안 필터에서 먼저 `401`이 나가서, 어떤 경로가 있는지 밖에서 알 수 없음) | `404 NOT_FOUND`, `405 METHOD_NOT_ALLOWED` |
| DB 제약 위반 (`DataIntegrityViolationException`) | `409 CONFLICT`. 기능별로 더 정확한 코드가 있으면 서비스에서 잡아 그 코드로 바꿈 (예: 로그인 기능의 가입·연결 동시 요청) |
| 예상하지 못한 예외 | `500 INTERNAL_ERROR`. 예외 메시지·스택은 **응답에 넣지 않고** 로그(ERROR)에만 남김 |

- Spring Security 필터에서 나는 401·403은 이 클래스를 거치지 않으므로 `AuthenticationEntryPoint`·`AccessDeniedHandler`에서 같은 형식으로 응답합니다 ([에러 응답 형식](#error-format)).
- WebSocket(STOMP) 메시지 처리 중 예외는 `@MessageExceptionHandler`로 잡아 `/user/queue/errors`에 같은 `code`를 보냅니다.
- 컨트롤러까지 오지 못하고 `/error`로 넘어온 오류(보안 필터가 거부한 요청, 필터에서 난 예외)도 `common`의 `JsonErrorController`가 같은 형식으로 바꿉니다. 이를 위해 보안 설정은 오류를 `/error`로 넘기는 경우(ERROR 디스패치)를 로그인 없이 통과시킵니다. 막으면 400·500이 모두 401로 바뀌어 원래 오류가 가려집니다.
- 여러 기능이 같이 쓰는 코드(`INVALID_INPUT`, `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `CONFLICT`, `ACCESS_DENIED`, `TOO_MANY_REQUESTS`, `INTERNAL_ERROR`)는 `common`의 `CommonErrorCode`에만 둡니다. 코드 문자열이 기능끼리 겹치지 않는지 테스트 하나로 확인하고, 새 코드를 만들면 설계 문서의 에러 표에도 추가합니다.

**로그**
- `@Slf4j`(SLF4J)로 남깁니다. `System.out.println`은 쓰지 않습니다.
- 레벨: **ERROR**는 사람이 고쳐야 하는 것(5xx, 재시도 후에도 실패한 외부 호출, 커밋 뒤 실행 실패), **WARN**은 예상했지만 눈여겨볼 것(외부 호출 재시도, 원본 비밀 헤더 불일치), **INFO**는 상태 변화(결제 승인·취소, 관리자 조치, 정지), **DEBUG**는 로컬에서만.
- **로그에 넣지 않는 것**: 비밀번호, Access·Refresh Token, 쿠키, `Authorization` 헤더, 티켓 ID, AI 입력 문장과 LLM 응답, 채팅 내용, 하루 기록 내용. 이메일은 앞 두 글자만 남기고 가립니다.
- 요청마다 ID를 붙여 MDC(`requestId`)에 넣고 모든 로그 줄에 찍습니다. CloudFront를 거친 요청은 CloudFront가 붙이는 `X-Amz-Cf-Id`를, 없으면 새 UUID를 씁니다. 응답 헤더 `X-Request-Id`로도 돌려줘서, 사용자가 겪은 오류를 로그에서 바로 찾게 합니다. 헤더 값은 길이와 문자(영문·숫자·`-`·`_`·`=`)를 확인하고, 맞지 않으면 새 UUID를 씁니다.
- 인증이 끝나면 `userId`도 MDC에 넣습니다. 요청이 끝날 때 MDC를 비웁니다 (스레드를 다시 쓰므로 비우지 않으면 다음 요청 로그에 남의 `userId`가 찍힘).
- Actuator는 `health`만 엽니다. `env`, `beans`, `heapdump` 같은 주소는 환경변수와 메모리 내용이 그대로 보이므로 열지 않습니다.
- 운영에서는 SQL 로그와 DEBUG를 켜지 않습니다. 로그는 표준 출력으로만 내고, 파일 크기 제한은 Docker가 합니다.

**설정과 비밀값**
- 프로필은 `local`(내 PC), `test`(테스트, Testcontainers), `prod`(운영) 세 개입니다. 공통 값은 `application.yml`, 프로필별 값은 `application-{프로필}.yml`.
- 프로필을 지정하지 않으면 `local`로 뜨게 합니다 (`spring.profiles.default: local`). 운영은 EC2의 `.env`에 `SPRING_PROFILES_ACTIVE=prod`를 적고, 테스트는 `@ActiveProfiles("test")`를 붙입니다.
- 설정 파일은 **비밀값 없이 커밋**하고, 비밀값은 `${GEMINI_API_KEY}`처럼 환경변수로만 받습니다. 로컬 비밀값은 `.env`(커밋 안 함)에 두고, 저장소에는 **이름만 적은 `.env.example`**을 둡니다. 새 비밀값을 추가한 PR은 `.env.example`도 함께 고칩니다.
- **Spring은 `.env`를 자동으로 읽지 않습니다.** IntelliJ에서 실행해도 읽히도록 `application-local.yml`의 `spring.config.import`에 넣습니다. 이 설정이 없으면 환경변수가 없다는 오류로 서버가 뜨지 않습니다.
  - `.env`는 **저장소 맨 위 폴더에 하나만** 둡니다 (로컬 Docker Compose와 같이 씀). 그런데 백엔드는 `backend/` 아래라, 어디서 실행하느냐에 따라 `.env`의 상대 위치가 달라집니다. 그래서 **두 경로를 모두** 적습니다: `optional:file:.env[.properties]`(맨 위 폴더에서 실행)와 `optional:file:../.env[.properties]`(`backend/`에서 `./gradlew bootRun`).
- `application-test.yml`에는 **가짜 값**(예: 테스트용 JWT 비밀키, `dummy` API 키)을 적어 커밋합니다. 테스트는 실제 토스·Gemini·LiveKit·구글을 부르지 않고 가짜 객체(`@MockitoBean`)로 바꿉니다. 저장소가 Public이라 CI에 비밀값을 넣지 않아도 테스트가 돌아야 합니다.
- 프론트의 `VITE_`로 시작하는 환경변수는 **빌드 결과에 그대로 들어가 누구나 볼 수 있습니다.** 공개해도 되는 값(토스 클라이언트 키, LiveKit 주소, 카카오맵 JavaScript 키)만 넣고 비밀값은 넣지 않습니다. 카카오 REST API 키·Admin 키는 프론트에 넣지 않습니다.
- 우리 앱 설정은 `app.` 아래에 두고(예: `app.ai.daily-limit`) `@ConfigurationProperties` record로 묶어 읽습니다. 곳곳에서 `@Value`로 꺼내지 않습니다.
  - record는 자동으로 빈이 되지 않으므로, 메인 클래스(`HaruIslandApplication`)에 **`@ConfigurationPropertiesScan`**을 붙입니다.
  - 기능별로 record를 나누고(예: `AiProperties`는 `app.ai`, `JwtProperties`는 `app.jwt`), 중첩된 값도 안쪽 record로 선언합니다. **안쪽 record 필드에는 `@Valid`를 붙여야** 그 안의 값까지 검증됩니다.
  - record에 **`@Validated`**와 검증 애노테이션(`@NotBlank`, `@Positive` 등)을 붙입니다.
  - **비어 있는지만 검사하면 안 됩니다.** 환경변수가 빠지면 Spring은 값을 비우지 않고 `${JWT_SECRET}` 글자를 그대로 넣어서 `@NotBlank`를 통과합니다. 뼈대에서 실제로 `prod` 설정이 빠진 채 앱이 뜨고 health도 `UP`인 것을 확인했습니다. 그래서 **형식이나 범위를 검사**합니다 (주소는 `@Pattern`, 숫자는 `@Positive`·`@Min`, 비밀키는 최소 길이와 `${`로 시작하지 않는지). 환경변수(예: `JWT_SECRET`)가 빠지면 요청이 들어온 뒤가 아니라 **서버가 뜰 때 바로 실패**해서, 설정이 빠진 채로 배포되는 일을 막습니다.

**프론트**
- 폴더는 **기능별**로 나눕니다: `src/features/{auth, island, world, calendar, chat, media, ai, shop, record, admin}` (맨 위 [패키지](#code-rules) 표와 같은 이름). 기능 폴더 안에 그 기능의 컴포넌트·훅·API 함수를 모으고, 다른 기능은 그 폴더의 `index.ts`가 내보낸 것만 씁니다. 여러 기능이 같이 쓰는 것(Axios 인스턴스, STOMP 클라이언트, 공통 UI, 유틸)은 `src/shared`에 둡니다.
- **서버 데이터는 TanStack Query 훅으로만** 다룹니다 (예: `useSchedules(islandId, range)`). 쿼리 키는 기능마다 한 파일에 모아 무효화할 때 같은 키를 씁니다.
- **Zustand에는 화면 상태만** 둡니다 (모달 열림, 조이스틱 입력, 접속자 좌표처럼 WebSocket으로 자주 바뀌는 값, 메모리에만 두는 Access Token). 서버에서 받은 일정·섬 정보를 Zustand에 복사하지 않습니다.
- **WebSocket으로 받은 서버 데이터는 TanStack Query 캐시에 반영합니다.** 채팅은 REST로 받은 기록과 WebSocket으로 온 새 메시지를 같은 쿼리 캐시에 붙이고(`setQueryData`), 일정은 알림을 받으면 다시 불러옵니다(`invalidateQueries`). 같은 데이터를 두 곳에 두지 않습니다.
- **3D 화면에서 매 프레임 바뀌는 값은 React 상태로 다루지 않습니다.** `useFrame` 안에서 `setState`나 Zustand `set`을 부르면 초당 60번 다시 그립니다. 아바타 좌표는 ref에 두고 `useFrame`에서 직접 옮기며, 스토어 값이 필요하면 구독(`useStore(...)`)하지 않고 `useStore.getState()`로 읽습니다.
- API 호출은 `src/shared`의 Axios 인스턴스 하나로만 합니다. 토큰 재발급과 에러 코드 처리를 그 한 곳에서 합니다. 이 인스턴스에는 `withCredentials: true`를 기본으로 넣어 Refresh 쿠키가 함께 가게 합니다.
- Node는 **24**로 맞춥니다. `frontend/.nvmrc`에 적어 두고 CI도 이 파일을 읽어서, 로컬과 CI가 같은 버전을 씁니다.
- 컴포넌트 파일은 PascalCase(`CalendarModal.tsx`), 훅은 `use`로 시작합니다.
- TypeScript는 `strict`를 켜고 `any`를 쓰지 않습니다. CI에서 타입 검사(`tsc --noEmit`), ESLint, Prettier 검사(`prettier --check`)를 돌리고 실패하면 머지하지 않습니다.

---

<a id="error-format"></a>
## 에러 응답 형식

모든 기능의 에러 응답은 아래 형식을 공통으로 씁니다. 에러 코드는 기능마다 `ErrorCode` enum으로 만들고, 이름은 기능끼리 겹치면 안 됩니다 (테스트가 확인함). 새 코드를 만들면 그 기능의 Swagger 명세에도 적습니다.

```json
{
  "code": "DUPLICATE_EMAIL",
  "message": "이미 가입된 이메일입니다",
  "timestamp": "2026-12-02T07:30:00Z"
}
```

| 필드 | 설명 |
|---|---|
| `code` | 에러 코드. **프론트는 이 값으로만 분기**합니다 |
| `message` | 사용자에게 보여줄 수 있는 한국어 문구. 문구는 바뀔 수 있으므로 분기 조건으로 쓰지 않습니다 |
| `timestamp` | 에러 발생 시각 (ISO 8601, UTC. 모든 시각과 같은 규칙, [공통 코드 규칙](#code-rules)) |
| `fieldErrors` | `INVALID_INPUT`일 때만 포함. 입력칸별 에러 목록 |

`INVALID_INPUT`은 어느 입력칸이 틀렸는지 알아야 화면에 표시할 수 있으므로 `fieldErrors`를 붙입니다.

```json
{
  "code": "INVALID_INPUT",
  "message": "입력값을 확인해 주세요",
  "timestamp": "2026-12-02T07:30:00Z",
  "fieldErrors": [
    { "field": "password", "message": "비밀번호는 8자 이상이어야 합니다" },
    { "field": "nickname", "message": "닉네임은 2~12자여야 합니다" }
  ]
}
```

- 서버는 `@RestControllerAdvice` 하나에서 모든 예외를 이 형식으로 바꿉니다. 각 컨트롤러가 따로 에러 응답을 만들지 않습니다.
- Spring Security 필터에서 나는 401·403은 컨트롤러를 거치지 않아서 `@RestControllerAdvice`가 잡지 못합니다. `AuthenticationEntryPoint`와 `AccessDeniedHandler`에서 같은 형식으로 직접 응답합니다.
- 서버 내부 오류(500)는 `code: "INTERNAL_ERROR"`로 응답하고, 예외 메시지나 스택 트레이스는 응답에 넣지 않습니다.

---

<a id="after-commit"></a>
## 커밋 뒤에 실행할 일

DB를 바꾼 뒤에 따라오는 Redis 정리, WebSocket 종료, 알림, LiveKit 내보내기는 **트랜잭션이 커밋된 뒤에만** 실행합니다. 서비스 메서드는 DB만 바꾸고 이벤트(예: `MemberSuspendedEvent`, `MemberWithdrawnEvent`, `IslandMemberRemovedEvent`, `RoleRevokedEvent`)를 발행하고, `@TransactionalEventListener(phase = AFTER_COMMIT)`가 받아서 처리합니다.
- 서비스 메서드 안에서 바로 부르면, 뒤에서 DB가 롤백됐는데 로그아웃·연결 종료만 먼저 일어나는 사고가 납니다 (정지되지 않았는데 쫓겨남).
- 반대로 커밋은 됐는데 Redis 처리가 실패할 수 있습니다. 리스너는 실패를 로그로 남기고 한 번 다시 시도합니다. 그래도 실패하면 **DB가 기준**이라 피해가 최대 30분(Access Token 수명)으로 끝납니다: 재발급은 DB의 정지·탈퇴 상태를 확인하고, 새 Access Token의 `role`은 DB에서 다시 읽기 때문입니다 .
- 정지, 정지 해제, 권한 회수, 탈퇴, 섬 나가기·내보내기, 신고 처리(정지)에 모두 같은 방식을 씁니다.
