# haru-island

지인끼리 3D 섬에 모여 일정을 함께 쓰는 서비스입니다.

- 처음이라면: [CONTRIBUTING.md의 처음 시작하기](CONTRIBUTING.md#getting-started)
- 브랜치·PR·커밋 규칙과 기능 담당: [CONTRIBUTING.md](CONTRIBUTING.md)
- 공통 코드 규칙과 역할 분담: [CONVENTIONS.md](CONVENTIONS.md)
- 기능별 명세 (규칙, 테이블, API, 에러 코드): [specs/](specs/README.md)

## 폴더

| 폴더 | 내용 |
|---|---|
| `backend/` | Spring Boot (Java 21, Gradle) |
| `frontend/` | React + Vite + TypeScript |
| `docker-compose.yml` | 로컬 개발용 PostgreSQL·Redis |

## 로컬에서 백엔드 실행하기

필요한 것: **JDK 21**, **Docker Desktop**. Gradle은 설치하지 않아도 됩니다 (`gradlew`가 받아 옵니다).

```bash
# 0. 저장소 받기 (처음 한 번)
git clone https://github.com/hodogu-021025/haru-island.git
cd haru-island

# 1. 비밀값 파일 만들기 (처음 한 번). DB_PASSWORD에는 아무 값이나, JWT_SECRET에는 32자 이상 아무 값이나 넣습니다.
cp .env.example .env

# 2. PostgreSQL과 Redis 띄우기
docker compose up -d

# 3. 백엔드 실행 (프로필을 지정하지 않으면 local)
cd backend
./gradlew bootRun
```

- 떴는지 확인: <http://localhost:8080/actuator/health> 에서 `{"status":"UP"}`
- API 문서(Swagger): <http://localhost:8080/swagger-ui.html> (local 프로필에서만 열립니다)
- **Windows PowerShell**에서는 `./gradlew` 대신 `.\gradlew bootRun`처럼 씁니다 (`gradlew.bat`이 실행됨). 나머지 명령은 같습니다.
- **IntelliJ**: `backend` 폴더를 열면 Gradle 프로젝트로 인식합니다. 저장소 맨 위 폴더를 열었다면 오른쪽 아래 "Load Gradle Project" 알림을 누릅니다. 그다음 `HaruIslandApplication`을 그대로 실행하면 됩니다. Lombok 때문에 "annotation processing을 켜겠냐"고 물으면 켭니다.
- `.env`는 저장소 맨 위 폴더에 두면 어디서 실행하든 읽힙니다.

### 자주 쓰는 명령

```bash
./gradlew spotlessApply   # 커밋 전: 코드 모양 자동 정렬
./gradlew build           # 빌드 + 테스트 + 코드 모양 확인 (CI와 같음. Docker가 켜져 있어야 함)
docker compose down       # DB·Redis 내리기
docker compose down -v    # 데이터까지 지우고 처음부터 (로컬 DB가 꼬였을 때)
```

### 문제가 생기면

| 증상 | 원인과 해결 |
|---|---|
| `password authentication failed for user "${DB_USERNAME}"` | `.env`가 없거나 값이 비어 있습니다. 1번을 다시 확인하세요 |
| 서버가 뜨지 않고 `app.jwt.secret은 32바이트 이상이어야 합니다` | `.env`에 `JWT_SECRET`이 없거나 32자보다 짧습니다. [.env.example](.env.example)을 보고 한 줄을 추가하세요 |
| `password authentication failed for user "haru"` | DB는 처음 만들 때의 비밀번호를 기억합니다. `.env`의 비밀번호를 바꿨거나 저장소를 다른 폴더에 다시 받았다면 `docker compose down -v` 후 다시 띄우세요 (로컬 DB 데이터가 지워집니다) |
| 테스트가 `Could not find a valid Docker environment`로 실패 | Docker Desktop이 꺼져 있습니다 |
| `spotlessJavaCheck` 실패 | `./gradlew spotlessApply`를 돌리고 다시 커밋하세요 |

## 로컬에서 프론트 실행하기

필요한 것: **Node 24** (`frontend/.nvmrc`. nvm을 쓰면 `nvm use`).

```bash
cd frontend
npm ci        # package-lock.json 그대로 설치 (npm install은 lock 파일을 바꿀 수 있음)
npm run dev
```

- <http://localhost:5173> 에서 열립니다. 기능별 개발 화면은 <http://localhost:5173/dev> 에 모여 있습니다 (개발 서버에서만).
- `/api`, `/ws`, 구글 로그인 경로는 Vite가 백엔드(`localhost:8080`)로 넘겨 줍니다. API를 쓰는 화면을 보려면 백엔드도 함께 띄웁니다.
- 라이브러리를 새로 추가할 때만 `npm install 패키지이름`을 쓰고, 바뀐 `package-lock.json`을 함께 커밋합니다.

### 자주 쓰는 명령

```bash
npm run format        # 커밋 전: 코드 모양 자동 정렬 (Prettier)
npm run typecheck     # 타입 검사
npm run lint          # ESLint
npm run build         # 빌드 (CI는 위 셋과 format:check, build를 돌림)
```

## 프론트 구조

| 폴더 | 내용 |
|---|---|
| `src/app/` | 앱 전체 준비물 (TanStack Query, 라우터), 첫 화면 |
| `src/features/{기능}/` | 기능별 컴포넌트·훅·API 함수. 기능 이름은 백엔드 패키지와 같습니다 |
| `src/shared/` | 여러 기능이 같이 쓰는 것: `api`(Axios 인스턴스, 에러 응답, QueryClient), `lib`(날짜 함수 등) |

- 다른 기능은 그 기능 폴더의 `index.ts`가 내보낸 것만 씁니다 (`@/features/chat`). 안쪽 파일을 직접 가져오면 ESLint가 막습니다.
- API는 `@/shared/api`의 `apiClient`로만 부릅니다. `axios`를 직접 가져오면 ESLint가 막습니다.
- 서버 데이터는 TanStack Query로만 다루고, Zustand에는 화면 상태(모달 열림, 조이스틱 입력 등)만 둡니다.
- 날짜를 서버에 보낼 때는 `toDateString(date)`를 씁니다. `toISOString()`은 UTC 날짜라 한국 시간 오전 9시 전에는 전날이 됩니다.

## 백엔드 구조

`com.haruisland` 아래를 기능별 패키지로 나눕니다: `auth`, `island`, `world`, `calendar`, `chat`, `media`, `ai`, `shop`, `record`, `admin`. 여러 기능이 같이 쓰는 코드는 `common`에 있습니다.

| `common`에 있는 것 | 쓰는 법 |
|---|---|
| 에러 응답 | 기능마다 `ErrorCode`를 구현한 enum을 만들고 `throw new BusinessException(코드)` |
| 시간 | `AppTime`을 주입받아 `now()`, `today()` 사용. `Instant.now()`, `LocalDate.now()`를 직접 부르지 않음 |
| 만든·고친 시각 | 엔티티가 `BaseTimeEntity`를 상속 |
| 로그인 사용자 | 컨트롤러에서 `@AuthenticationPrincipal AuthUser user`. 테스트에서는 `@WithAuthUser` |
| 통합 테스트 | 테스트 클래스에 `@IntegrationTest` (실제 PostgreSQL·Redis, MockMvc, 고정할 수 있는 시계) |
| 호출 횟수 제한 | `RateLimiter`와 `RateLimitProperties`(한도)를 주입받아 `checkIp("signup", request, limits.publicApi())`, `checkUser("report", user.userId(), limits.report())`, `checkUserDaily(...)`. 넘으면 `429 TOO_MANY_REQUESTS`. 로그인 실패처럼 실패만 셀 때는 비교 전에 `tryAttempt`, 틀리면 `recordFailure`, 맞으면 `clearFailures`. 한도 숫자는 `application.yml`의 `app.rate-limit` ([specs/rate-limit.md](specs/rate-limit.md)) |
| 사용자 IP | `ClientIpResolver.resolve(request)`. CloudFront 뒤에서는 `CloudFront-Viewer-Address`의 IP (원본 비밀 헤더 검사 필터 `OriginSecretFilter`가 `TRUSTED_PROXY_ATTRIBUTE`를 넣은 요청만. 운영에서 이 헤더가 없거나 틀린 요청은 403, [specs/rate-limit.md](specs/rate-limit.md#origin-secret)) |

DB 테이블은 Flyway 마이그레이션으로만 만듭니다. 규칙은 [backend/src/main/resources/db/migration/README.md](backend/src/main/resources/db/migration/README.md)에 있습니다.
