# 협업 규칙

haru-island 팀이 브랜치, PR, 커밋을 같은 방식으로 다루기 위한 규칙입니다.

처음이라면 바로 아래 **처음 시작하기**부터 따라 하고, 나머지 규칙은 첫 PR을 올릴 때 찾아봅니다.

<a id="getting-started"></a>
## 처음 시작하기

1. 저장소를 받고 [README.md](README.md)대로 백엔드와 프론트를 한 번씩 띄워 봅니다 (`/actuator/health`가 `UP`, `localhost:5173`에 첫 화면).
2. [CONVENTIONS.md](CONVENTIONS.md)의 **"1. 꼭 지킬 것"**과 **"3. 기능 하나 만드는 순서"**를 읽습니다. 나머지는 해당 코드를 쓸 때 찾아보면 됩니다.
3. [specs/](specs/README.md)에서 **내 기능의 명세**를 읽습니다. 만들 것(규칙, 테이블, API, 에러 코드)이 적혀 있습니다. 명세와 다르게 만들어야 하면 혼자 바꾸지 말고 팀장과 먼저 이야기합니다.
4. **첫 PR 연습**: 내 기능 폴더의 `frontend/src/features/{기능}/DevPage.tsx` 문구를 한 줄 고쳐서 올려 봅니다. 브랜치 이름·커밋·PR·리뷰·CI까지 한 바퀴 돌아보는 연습이고, 각자 다른 파일이라 충돌이 나지 않습니다. 예를 들어 donggu1121(이니셜 `dgu`, 섬 기능)이라면:
   ```bash
   git switch dev && git pull
   git switch -c chore/first-pr-dgu
   # frontend/src/features/island/DevPage.tsx 의 문구를 고친 뒤
   cd frontend && npm run format && npm run typecheck && npm run lint && cd ..
   git add frontend/src/features/island/DevPage.tsx
   git commit -m "chore: 섬 개발 화면 문구 수정"
   git push -u origin chore/first-pr-dgu
   ```
   GitHub에서 `dev`를 대상으로 PR을 엽니다(제목 `[섬·실시간·채팅][Chore] 섬 개발 화면 문구 수정`, 2팀이면 `[일정·AI·관리자·상점]`). 리뷰어는 바꾼 파일의 코드 오너(내 묶음의 팀장)가 자동으로 지정되니 따로 고르지 않습니다. CI 두 개가 초록색이 되는지 확인합니다.
5. 아래 "첫 작업"부터 시작합니다. 다른 담당의 기능이 아직 없어도 기다리지 않습니다.
   - **백엔드**: 다른 기능이 필요하면 그 담당과 공개 클래스(`XxxFacade`)의 메서드 모양을 먼저 정하고, 상대가 만들기 전에는 테스트에서 가짜로 바꿔 씁니다.
   - **로그인이 머지되기 전**에는 Swagger나 브라우저로 API를 부르면 모두 `401`입니다. 그동안은 테스트에서 `@WithAuthUser`로 로그인한 요청을 만들어 확인합니다 ([예시](CONVENTIONS.md#howto)).
   - **프론트**: 내 화면은 3D에 붙기 전까지 개발용 주소 `http://localhost:5173/dev/{기능}`에서 띄워 봅니다. 각 기능 폴더의 `DevPage.tsx`를 고치면 되고, 라우터는 건드리지 않습니다. 3D에 붙이는 일은 팀장이 합니다.

### 첫 작업 (1단계)

| 담당 | 먼저 할 일 | 누구에게 필요한가 |
|---|---|---|
| 팀장 | **`users` 테이블과 `User` 엔티티를 가장 먼저** (다른 테이블이 이걸 가리킴)<br>로그인 API 명세(가입·로그인·재발급·로그아웃) 공유 → 가입·로그인과 JWT 인증 필터<br>3D 섬 기본 장면, 아바타 이동과 충돌<br>1단계가 끝날 때 첫 배포 | 모두 (로그인해야 다른 API를 부를 수 있음) |
| donggu1121 | 호출 횟수 제한 공통 기능(사용자 IP 판별 포함)<br>`islands`·`island_members` 테이블, 가입 이벤트(`UserSignedUpEvent`)를 받아 내 섬을 만드는 리스너, `IslandFacade.requireMember` | 팀장(가입·로그인), kpj9218·weenybeeny03·fhxjzk·DOHYEON0330(섬 멤버 확인) |
| kpj9218 | STOMP 엔드포인트와 프론트 STOMP 클라이언트(재연결, 종료 코드 처리)<br>팀장과 접속자·좌표 스토어 모양 정하기 | 팀장(3D 아바타), weenybeeny03(채팅) |
| weenybeeny03 | `chat_messages` 테이블, 채팅 저장과 기록 조회 API, 금칙어 가리기<br>채팅창 화면(`/dev/chat`) | 2단계 채팅 |
| fhxjzk | `schedules` 테이블, 일정 조회·추가·수정·삭제 API와 권한<br>캘린더 모달 화면(`/dev/calendar`) | DOHYEON0330(AI 일정 조회), 3단계 캘린더 |
| DOHYEON0330 | AI 창과 음성 인식 화면(`/dev/ai`), Gemini 키 발급, 일정 초안 API<br>1단계 인증이 끝나면 `/admin` 화면 틀 | weenybeeny03·Leedong77(관리자 화면을 붙일 자리) |
| Leedong77 | **`wallets` 테이블과, 가입 이벤트(`UserSignedUpEvent`)를 받아 지갑을 만드는 리스너를 가장 먼저**<br>토스 테스트 키 발급, 패키지·아이템 테이블, 상점 화면(`/dev/shop`) | 팀장(가입) |

- 외부 서비스 키(구글, Gemini, 토스, LiveKit, 카카오맵)는 맡은 사람이 발급합니다. 비밀값은 `.env`에만 두고, 새로 추가하면 `.env.example`에 이름만 적습니다.
- 첫 마이그레이션 파일을 만들 때 파일 이름 규칙(`V{yyyyMMdd_HHmmss}__{할_일}.sql`)을 꼭 지킵니다. CI가 확인합니다.
- 회원을 가리키는 컬럼(`user_id` 등)은 `BIGINT NOT NULL REFERENCES users (id)`로 만듭니다. 자세한 방법과 이름을 보여 주는 법은 [specs/users.md](specs/users.md)에 있습니다.

### 막혔을 때

| 상황 | 할 일 |
|---|---|
| CI의 `backend build`가 실패 | Actions 화면의 로그에서 실패한 테스트 이름을 봅니다. `ArchitectureRulesTest`면 코드 규칙을 어긴 것이고, 어떤 클래스가 어떤 규칙을 왜 어겼는지 한국어로 나옵니다 |
| `spotlessJavaCheck` 또는 Prettier 검사 실패 | `./gradlew spotlessApply` 또는 `npm run format`을 돌리고 다시 커밋합니다 |
| 마이그레이션 검사 실패 | 메시지대로 파일 이름을 고칩니다. 이미 머지된 파일을 고쳤다면 되돌리고 새 파일을 만듭니다 |
| 다른 담당의 기능이 필요한데 아직 없음 | 그 담당과 `XxxFacade` 메서드 모양(이름, 인자, 반환)을 먼저 정하고, 테스트에서는 `@MockitoBean`으로 가짜를 씁니다 |
| 명세에 없는 경우를 만남 | 혼자 정하지 말고 팀 채팅이나 PR에서 묻습니다. 정해지면 `specs/`에 적습니다 |

## 브랜치 구조

| 브랜치 | 역할 |
|---|---|
| `main` | 배포용. `dev`가 안정됐을 때만 `dev → main` PR로 반영합니다. |
| `dev` | 통합용이자 기본 브랜치. 모든 작업 PR은 여기로 보냅니다. |
| `<타입>/<작업내용>-<이니셜>` | 개인 작업용. `dev`에서 만들고(`hotfix`만 `main`에서), 머지되면 자동으로 삭제됩니다. |

`main`과 `dev`에는 직접 push할 수 없습니다. 반드시 PR을 열고 **바꾼 파일의 코드 오너 승인**을 받아야 머지됩니다 (아래 [리뷰 규칙](#리뷰-규칙)).

## 브랜치 이름

**형식**: `<타입>/<작업내용>-<이니셜>`

| 타입 | 용도 | 예시 |
|---|---|---|
| `feature` | 새 기능 | `feature/login-hdg` |
| `fix` | 버그 수정 | `fix/signup-validation-hdg` |
| `refactor` | 동작 변화 없는 코드 개선 | `refactor/api-client-hdg` |
| `docs` | 문서 | `docs/readme-setup-hdg` |
| `chore` | 설정, 패키지 등 | `chore/eslint-config-hdg` |
| `hotfix` | `main`에서 급하게 고치는 수정 | `hotfix/crash-on-start-hdg` |

- 전부 **소문자**로 쓰고, 단어는 **하이픈(`-`)**으로 잇습니다.
- 작업 내용은 **영어**로 씁니다. 한글 브랜치 이름은 터미널이나 CI에서 깨질 수 있습니다.
- 이니셜은 아래 표에 정한 **2~3글자 소문자**를 씁니다.

### 팀원 이니셜

| GitHub 아이디 | 이니셜 |
|---|---|
| hodogu-021025 | `hdg` |
| DOHYEON0330 | `kdh` |
| kpj9218 | `kpj` |
| fhxjzk | `csh` |
| weenybeeny03 | `cyb` |
| Leedong77 | `ldh` |
| donggu1121 | `dgu` |

이니셜을 바꾸거나 새 팀원이 들어오면 팀장에게 알려 주세요. 팀장이 이 표를 고칩니다.

## PR 제목

**형식**: `[묶음][타입] 작업 내용`

```
[섬·실시간·채팅][Feature] 섬 초대 링크 만들기
[일정·AI·관리자·상점][Fix] 일정 제목 길이 검사 수정
[공통][Refactor] API 호출 로직 분리
```

- **묶음**은 바꾼 코드가 속한 묶음입니다 (아래 [묶음과 팀장](#묶음과-팀장)). 목록에서 어느 팀장이 볼 PR인지 바로 구분하려고 맨 앞에 둡니다.
  - `[섬·실시간·채팅]`: 1팀 (리뷰 kpj9218)
  - `[일정·AI·관리자·상점]`: 2팀 (리뷰 fhxjzk)
  - `[통합]`: 두 묶음의 코드를 함께 바꿈 (두 팀장이 각자 승인)
  - `[공통]`: 묶음 밖(공통 코드, 로그인, 3D 장면, 설정, 규칙 문서, 배포) (리뷰 hodogu-021025)
  - 묶음 이름은 위 글자 그대로 씁니다 (가운뎃점 `·`). 그래야 PR 목록에서 제목으로 검색하거나 눈으로 훑을 때 같은 묶음끼리 모입니다.
- 타입은 브랜치 타입과 맞춥니다: `Feature`, `Fix`, `Refactor`, `Docs`, `Chore`, `Hotfix`
- 작성자는 PR에 표시되므로 제목에 이니셜을 쓰지 않습니다.
- 관련 이슈가 있으면 본문에 `closes #이슈번호`를 적습니다. 머지되면 이슈가 자동으로 닫힙니다.
- PR 대상(base)은 항상 `dev`입니다. `hotfix`만 `main`으로 보내고, 머지 후 `dev`에도 반영합니다.

## 커밋 메시지

**형식**: `<타입>: <요약>`

```
feat: 로그인 폼 UI 추가
fix: 회원가입 시 이메일 중복 검사 누락 수정
docs: README에 로컬 실행 방법 추가
```

| 타입 | 용도 |
|---|---|
| `feat` | 새 기능 |
| `fix` | 버그 수정 |
| `refactor` | 동작 변화 없는 코드 개선 |
| `test` | 테스트 추가·수정 |
| `docs` | 문서 |
| `chore` | 설정, 패키지, 빌드, CI, 포맷팅만 바꾼 것 |

- 타입은 **영어 소문자**로 쓰고, 요약은 한국어나 영어 중 편한 쪽으로 씁니다.
- 헷갈리기 쉬운 경우는 타입을 늘리지 않고 아래처럼 정합니다.
  - GitHub Actions 워크플로, `build.gradle`, `package.json`, `Dockerfile` 수정 → `chore` (예: `chore: GitHub Actions CI 워크플로 추가`)
  - 포맷팅만 바꾼 것(Prettier·Spotless 적용, ESLint 경고 정리, 들여쓰기) → `chore`. 동작은 같고 구조를 바꾼 것은 `refactor`
  - `hotfix` 브랜치의 커밋 → `fix`
- 요약은 **무엇을 했는지** 50자 안쪽으로 쓰고 끝에 마침표를 찍지 않습니다. "수정", "작업 중"처럼 내용을 알 수 없는 메시지는 쓰지 않습니다.
- **커밋 하나에는 한 가지 일만** 담습니다. 기능 추가와 상관없는 코드 정리가 섞이면 커밋을 나눕니다.
- 이유를 남길 필요가 있으면 요약 아래 한 줄을 비우고 본문에 **왜** 바꿨는지 적습니다.
- 머지 방식이 Merge commit이라 작업 브랜치의 커밋이 `dev` 기록에 그대로 남습니다. 나중에 `git log`로 찾아볼 수 있게 **PR에 들어가는 모든 커밋**이 위 형식을 지켜야 합니다.
- 작업 중에 `임시 저장` 같은 커밋을 만들었다면 **push하기 전에** `git commit --amend`나 `git rebase -i`로 합치거나 메시지를 고칩니다. 이미 push해서 리뷰가 시작된 커밋은 다시 쓰지 않습니다 (force push가 필요하고, 리뷰어가 보던 커밋이 사라집니다).

## 작업 흐름

```bash
# 1. 최신 dev 받기
git switch dev
git pull

# 2. 작업 브랜치 만들기
git switch -c feature/login-hdg

# 3. 작업하고 커밋
git add .
git commit -m "feat: 로그인 폼 UI 추가"

# 4. 올리기
git push -u origin feature/login-hdg
```

5. GitHub에서 `dev`를 대상으로 PR을 엽니다. 본문 양식은 자동으로 채워집니다.
6. 리뷰어는 바꾼 파일의 코드 오너(내 묶음의 팀장)가 자동으로 지정되니 따로 고르지 않습니다.
7. 코드 오너 승인과 코멘트 해결이 끝나면 머지합니다.
8. 머지되면 GitHub의 작업 브랜치는 자동으로 삭제됩니다. 로컬 브랜치는 `git switch dev` → `git pull` → `git branch -d <브랜치이름>`으로 지웁니다.

## 리뷰 규칙

- 기능을 두 묶음으로 나누고 묶음마다 **팀장**이 PR을 검토합니다 (아래 [묶음과 팀장](#묶음과-팀장)).
- **바꾼 파일의 코드 오너 중 한 명의 승인**이 있어야 머지됩니다. 코드 오너는 [.github/CODEOWNERS](.github/CODEOWNERS)에 정의돼 있고, PR을 열면 리뷰어로 자동 지정됩니다.
  - 묶음 폴더의 코드 오너는 **그 묶음의 팀장 한 명**입니다. 그래서 1팀 PR은 1팀장, 2팀 PR은 2팀장만 리뷰어로 지정되고, 그 팀장의 승인으로 머지됩니다.
  - 공통 코드(`common`, `auth`), 설정(`build.gradle`, `package.json`, `.github/`), 규칙 문서(`CONVENTIONS.md`, `CONTRIBUTING.md`), 3D 장면은 **hodogu-021025(총괄 팀장)**가 봅니다.
  - **두 묶음에 걸친 PR(`[통합]`)**은 파일마다 그 코드 오너의 승인이 필요해서, 두 팀장이 각자 승인합니다.
- 다른 기능의 코드를 건드렸다면 그 기능의 담당자에게 PR 링크를 알려 주세요. 승인은 필요 없지만, 코멘트를 남기면 머지 전에 해결해야 합니다.
- PR 작성자 본인은 자기 PR을 승인할 수 없습니다.
  - **묶음 팀장이 올린 PR**은 그 묶음에 다른 코드 오너가 없어서 승인을 채울 수 없습니다. 총괄 팀장이 확인한 뒤 관리자 권한으로 머지합니다.
  - **총괄 팀장이 올린 PR**은 바꾼 코드의 묶음 팀장(묶음 밖이면 kpj9218)에게 리뷰와 승인을 받은 뒤 관리자 권한으로 머지합니다.
- 승인 뒤에 새 커밋을 올리면 승인이 취소되므로 다시 받아야 합니다.
- 리뷰 코멘트가 모두 해결(Resolve)돼야 머지됩니다.
- **CI 검사 두 개(`backend build`, `frontend build`)가 통과해야** 머지됩니다. 백엔드만 고쳐도 프론트 검사가 함께 돌고, 반대도 같습니다. 실패하면 Actions 화면에서 로그를 보고 고친 뒤 다시 push합니다.
- 머지 방식은 **Merge commit만** 사용합니다(`작업 브랜치 → dev`, `dev → main` 모두). Squash와 Rebase는 꺼져 있습니다.

## 리뷰할 때 확인할 것

팀장마다 보는 깊이가 달라지지 않게, 승인 전에 아래를 확인합니다. 확인한 것과 결과를 리뷰 본문에 적습니다.

1. **최신 `dev`와 합쳐 보기**: 충돌이 없는지. 저장소 규칙이 "dev 최신 반영"을 요구하지 않아서, 각자 통과한 두 PR이 합쳐져 깨지는 것은 CI가 잡지 못합니다.
2. **바뀐 쪽 검사**: 백엔드를 바꿨으면 `./gradlew clean build`, 프론트를 바꿨으면 `npm ci` → `typecheck` → `lint` → `format:check` → `build`.
3. **마이그레이션**: 새 파일이 있으면 `backend/scripts/check-migration-versions.sh origin/dev`. 열린 다른 PR과 버전 순서도 봅니다 (먼저 머지된 쪽보다 앞이면 이름을 바꿔야 함).
4. **명세와 대조**: `specs/`의 규칙·API·에러 코드와 같은지, 다르면 명세도 함께 고쳤는지.
5. **직접 해 보기**: API는 실제 서버로 불러 보고, 화면이 바뀌었으면 띄워서 봅니다 (좁은 화면 375px 포함).
6. **이전 리뷰 반영**: 다시 올라온 PR이면 지난 리뷰의 항목이 모두 반영됐는지.

## 기능 담당

기능별로 담당자를 정해 개발합니다. 각 기능이 맡는 일의 자세한 범위와 담당끼리 주고받을 것은 [CONVENTIONS.md의 역할 분담](CONVENTIONS.md#roles)에 있습니다.

| 기능 | 담당자 | 묶음 |
|---|---|---|
| 로그인, 3D 장면과 기능 연동, 배포 인프라 | hodogu-021025 (총괄 팀장) | - |
| 섬과 멤버, 호출 횟수 제한 공통 기능 | donggu1121 | 1팀 |
| 실시간 동기화, 알림 채널 → 음성·화상 | kpj9218 | 1팀 (팀장) |
| 채팅, 신고·경고, 채팅 관리 | weenybeeny03 | 1팀 |
| 캘린더, 하루 기록, 여행 계획 | fhxjzk | 2팀 (팀장) |
| AI 섬지기, 관리자 기본(화면 틀·대시보드·회원 정지·조치 이력) | DOHYEON0330 | 2팀 |
| 결제와 상점, 문의·공지 | Leedong77 | 2팀 |

<a id="묶음과-팀장"></a>
### 묶음과 팀장

코드가 많이 맞물리는 기능끼리 두 묶음으로 나눴습니다. 묶음 팀장은 자기 묶음의 PR을 검토하고 승인합니다. 총괄 팀장(hodogu-021025)은 묶음 밖의 코드와 머지를 맡습니다.

문서들(이 문서, `CONVENTIONS.md`, `specs/`)에서 그냥 **"팀장"이라고 쓰면 총괄 팀장(hodogu-021025)**을 뜻합니다. 묶음의 팀장은 **1팀장(kpj9218)·2팀장(fhxjzk)**으로 씁니다.

| 묶음 | 팀장 | 기능 (백엔드 패키지 · 프론트 폴더 · 명세) |
|---|---|---|
| **1팀: 섬·실시간·채팅** | kpj9218 | `island`, `world`, `chat`, `media` · `features/island`, `chat`, `media`, `world/sync`, `shared/ws` · `island.md`, `world.md`, `chat.md`, `media.md` |
| **2팀: 일정·AI·관리자·상점** | fhxjzk | `calendar`, `record`, `ai`, `admin`, `shop` · `features/calendar`, `record`, `ai`, `admin`, `shop` · `calendar.md`, `trip.md`, `record.md`, `ai.md`, `admin.md`, `shop.md` |

- **1팀**: 섬 입장이 실시간 동기화의 출발점이고, 채팅은 실시간 연결과 섬 채널 위에서 돕니다.
- **2팀**: AI가 캘린더의 일정 추가·조회를 쓰고, 관리자 화면 틀에 문의·공지·결제 화면이 들어갑니다.
- 마이그레이션 폴더와 `specs/errors.md`(에러 코드 표)는 모든 기능이 함께 쓰는 곳이라 두 팀장 모두 승인할 수 있습니다 (마이그레이션 버전 순서는 CI가 검사).
- AI 코딩 도구는 [AGENTS.md](AGENTS.md)(Claude Code는 `CLAUDE.md`를 거쳐)를 먼저 읽습니다. 이 문서와 규칙이 바뀌면 그 파일도 함께 고칩니다.
- 두 묶음이 맞닿는 곳: 캘린더·여행 실시간 갱신(2팀 ↔ 1팀 실시간), 대시보드 숫자(2팀 관리자 ↔ 1팀 섬 수·접속자·신고), 신고 처리의 정지·조치 이력(1팀 채팅 ↔ 2팀 관리자). 이런 PR은 상대 묶음 팀장에게도 링크를 알립니다.
