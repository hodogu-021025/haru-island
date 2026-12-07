# AI 코딩 도구용 안내

haru-island 저장소에서 일하는 AI 도구(Claude Code, Codex, Cursor 등)가 먼저 읽는 파일입니다. 사람이 읽는 원본 규칙은 아래 문서이고, 여기는 빠뜨리기 쉬운 것만 모았습니다. 둘이 다르면 원본 문서가 맞습니다.

- [CONVENTIONS.md](CONVENTIONS.md): 코드 규칙. 특히 **"1. 꼭 지킬 것"**과 **"3. 기능 하나 만드는 순서"**
- [CONTRIBUTING.md](CONTRIBUTING.md): 브랜치·커밋·PR·리뷰 규칙, 기능 담당과 묶음
- [specs/](specs/README.md): 기능별 설계. 코드를 쓰기 전에 그 기능의 명세를 읽고, 명세와 다르게 만들면 명세도 함께 고칩니다

## 작업 흐름

1. **브랜치**: 최신 `dev`에서 `<타입>/<작업내용>-<이니셜>`로 만듭니다 (예: `feature/trip-api-csh`). 타입은 `feature`·`fix`·`refactor`·`docs`·`chore`, 이니셜은 CONTRIBUTING.md의 팀원 이니셜 표. `dev`·`main`에 직접 push하지 않습니다.
2. **커밋 메시지**: `<타입>: <요약>`을 한국어로 씁니다 (예: `feat: 여행 장소 순서 바꾸기`).
3. **커밋 전 검사**: 백엔드를 바꿨으면 `cd backend && ./gradlew spotlessApply build`, 프론트를 바꿨으면 `cd frontend && npm run format && npm run typecheck && npm run lint && npm run build`. 통과하지 않으면 PR을 열지 않습니다.
4. **PR**: 대상은 `dev`. 본문은 PR 템플릿(`.github/pull_request_template.md`)을 채웁니다.

## PR 제목: `[묶음][타입] 작업 내용`

맨 앞의 묶음은 **바꾼 코드가 속한 묶음**이고, 같은 묶음의 다른 팀원이 리뷰합니다. 글자를 그대로 씁니다 (가운뎃점 `·`).

| 제목 앞 | 이럴 때 (바꾼 폴더) |
|---|---|
| `[섬·실시간·채팅]` | 백엔드 `island`·`world`·`chat`·`media`, 프론트 `features/island`·`chat`·`media`·`world/sync`, `shared/ws` |
| `[일정·AI·관리자·상점]` | 백엔드 `calendar`·`record`·`ai`·`admin`·`shop`, 프론트 `features/calendar`·`record`·`ai`·`admin`·`shop` |
| `[통합]` | 위 두 묶음의 코드를 함께 바꿈 |
| `[공통]` | 묶음 밖: `common`, `auth`, 3D 장면(`features/world`), `app`, 설정, 규칙 문서, 배포 |

- 타입은 브랜치 타입과 맞춥니다: `Feature`·`Fix`·`Refactor`·`Docs`·`Chore`·`Hotfix`. 예: `[일정·AI·관리자·상점][Feature] 여행 계획 API`
- 같은 묶음의 명세(`specs/`)·마이그레이션·`specs/errors.md`를 함께 바꾸는 것은 그 묶음으로 봅니다.

## 리뷰어와 머지

- **리뷰어를 직접 지정하지 않습니다.** `.github/CODEOWNERS`가 바꾼 파일의 코드 오너(같은 묶음의 다른 두 명)를 자동으로 지정하고, 그중 한 명이 승인하면 됩니다. 마이그레이션·`specs/errors.md`는 두 팀장 중 한 명이 승인합니다.
- 머지는 승인을 받은 뒤 팀장이나 총괄 팀장이 합니다. 스스로 머지하거나 승인 없이 머지하지 않습니다.
- 리뷰를 맡았다면 CONTRIBUTING.md의 **"리뷰할 때 확인할 것"** 순서대로 확인하고, 확인한 것과 결과를 리뷰 본문에 적습니다.

## 자주 놓치는 것

- **다른 기능의 코드**는 그 기능의 공개 입구(백엔드 `XxxFacade`, 프론트 `index.ts`)로만 씁니다. 다른 기능 폴더를 직접 고쳐야 하면 그 담당자와 먼저 이야기합니다.
- **마이그레이션**: 새 파일 버전은 `dev`의 마지막 버전보다 뒤여야 합니다 (`backend/scripts/check-migration-versions.sh origin/dev`). 이미 머지된 파일은 고치지 않고 새 파일을 만듭니다.
- **테스트의 고정 회원 번호**는 클래스마다 다른 백 단위 번호대를 쓰고, `@Transactional` 없이 커밋하는 테스트는 `@AfterEach`에서 넣은 행을 지웁니다 (CONVENTIONS.md 백엔드 테스트).
- **입력 오류 문구**(`@NotBlank` 등의 `message`)는 한국어로 씁니다. 프론트가 그대로 보여 줍니다.
- **비밀값**: 공개 저장소입니다. `.env`, 키, 토큰을 커밋하지 않고, 새 비밀값 이름만 `.env.example`에 적습니다.
- **날짜 문자열**은 `toISOString()`이 아니라 `@/shared/lib`의 `toDateString()`으로 만듭니다 (시각은 `toISOString()` 가능).
