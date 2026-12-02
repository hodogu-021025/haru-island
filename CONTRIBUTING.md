# 협업 규칙

haru-island 팀이 브랜치, PR, 커밋을 같은 방식으로 다루기 위한 규칙입니다.

## 브랜치 구조

| 브랜치 | 역할 |
|---|---|
| `main` | 배포용. `dev`가 안정됐을 때만 `dev → main` PR로 반영합니다. |
| `dev` | 통합용이자 기본 브랜치. 모든 작업 PR은 여기로 보냅니다. |
| `<타입>/<작업내용>-<이니셜>` | 개인 작업용. `dev`에서 만들고, 머지되면 삭제합니다. |

`main`과 `dev`에는 직접 push할 수 없습니다. 반드시 PR을 열고 **hodogu-021025 + 리뷰어 1명, 총 2명의 승인**을 받아야 머지됩니다.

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
| DOHYEON0330 | |
| kpj9218 | |
| fhxjzk | |
| weenybeeny03 | |
| Leedong77 | |
| donggu1121 | |

비어 있는 칸은 각자 정해서 이 표에 채워 주세요.

## PR 제목

**형식**: `[타입] 작업 내용`

```
[Feature] 로그인 페이지 구현
[Fix] 회원가입 이메일 검증 오류 수정
[Refactor] API 호출 로직 분리
```

- 타입은 브랜치 타입과 맞춥니다: `Feature`, `Fix`, `Refactor`, `Docs`, `Chore`, `Hotfix`
- 작성자는 PR에 표시되므로 제목에 이니셜을 쓰지 않습니다.
- 관련 이슈가 있으면 본문에 `closes #이슈번호`를 적습니다. 머지되면 이슈가 자동으로 닫힙니다.
- PR 대상(base)은 항상 `dev`입니다. `hotfix`만 `main`으로 보내고, 머지 후 `dev`에도 반영합니다.

## 작업 흐름

```bash
# 1. 최신 dev 받기
git switch dev
git pull

# 2. 작업 브랜치 만들기
git switch -c feature/login-hdg

# 3. 작업하고 커밋
git add .
git commit -m "로그인 폼 UI 추가"

# 4. 올리기
git push -u origin feature/login-hdg
```

5. GitHub에서 `dev`를 대상으로 PR을 엽니다. 본문 양식은 자동으로 채워집니다.
6. 오른쪽 **Reviewers**에서 리뷰어를 1명 이상 지정합니다. hodogu-021025는 코드 오너라서 자동으로 지정됩니다.
7. 승인 2명과 코멘트 해결이 끝나면 머지합니다.
8. 머지된 작업 브랜치는 삭제합니다.

## 리뷰 규칙

- **승인 2명**이 있어야 머지되고, 그중 1명은 반드시 코드 오너(hodogu-021025)여야 합니다. 코드 오너는 [.github/CODEOWNERS](.github/CODEOWNERS)에 정의돼 있습니다.
- 나머지 1명은 PR 작성자가 Reviewers에서 지정한 팀원에게 받습니다. (GitHub는 지정한 사람이 아닌 다른 팀원의 승인도 인정하므로, 지정한 리뷰어가 승인하는 것을 팀 약속으로 합니다.)
- PR 작성자 본인은 자기 PR을 승인할 수 없습니다.
- 승인 뒤에 새 커밋을 올리면 승인이 취소되므로 다시 받아야 합니다.
- 리뷰 코멘트가 모두 해결(Resolve)돼야 머지됩니다.
