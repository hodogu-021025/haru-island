# 공통 코드 규칙과 역할 분담

7명이 같은 모양으로 코드를 쓰고, 서로 기다리지 않고 개발하기 위한 문서입니다.

| 알고 싶은 것 | 볼 곳 |
|---|---|
| 처음 무엇부터 하나 | [CONTRIBUTING.md의 처음 시작하기](CONTRIBUTING.md#getting-started) |
| 브랜치·PR·커밋 규칙 | [CONTRIBUTING.md](CONTRIBUTING.md) |
| 실행 방법 | [README.md](README.md) |
| 내 기능의 설계 (규칙, 테이블, API, 에러 코드) | [specs/](specs/README.md) |
| 코드를 어떻게 써야 하나 | 이 문서 |

**이 문서를 읽는 법**: [1. 꼭 지킬 것](#must)과 [3. 기능 하나 만드는 순서](#howto)만 먼저 읽으면 시작할 수 있습니다. 나머지는 해당 코드를 쓸 때 찾아봅니다.

- 규칙과 다르게 짜야 할 이유가 생기면 혼자 정하지 말고 PR이나 팀 채팅에서 먼저 이야기합니다.
- 규칙을 바꾸려면 이 문서를 PR로 고치고 팀장(hodogu-021025)의 승인을 받습니다.

## 목차
1. [꼭 지킬 것 (한 장 요약)](#must)
2. [역할 분담](#roles)
3. [기능 하나 만드는 순서](#howto)
4. [규칙 상세](#code-rules)
5. [에러 응답 형식](#error-format)
6. [커밋 뒤에 실행할 일](#after-commit)
7. [이미 설정돼 있는 것](#preset)

<a id="must"></a>
## 1. 꼭 지킬 것 (한 장 요약)

"자동"은 어기면 CI가 실패해서 머지되지 않는 규칙이고, "리뷰"는 사람이 확인하는 규칙입니다. 자동 검사가 실패하면 어떤 규칙을 왜 어겼는지 한국어로 알려 줍니다.

| # | 규칙 | 확인 |
|---|---|---|
| 1 | 다른 기능은 **공개 입구로만** 씁니다. 백엔드는 그 기능 패키지 바로 아래의 `XxxFacade`, 프론트는 그 기능 폴더의 `index.ts` | 자동 |
| 2 | 섬 멤버 확인은 **`IslandFacade.requireMember(islandId, userId)` 하나로만** 합니다 | 리뷰 |
| 3 | 로그인한 사용자는 **`@AuthenticationPrincipal AuthUser`에서만** 꺼냅니다. 요청 본문·경로·쿼리로 받은 내 `userId`는 믿지 않습니다 | 리뷰 |
| 4 | 현재 시각과 오늘 날짜는 **`AppTime`에서만** 꺼냅니다. 시각은 `Instant`, 날짜는 `LocalDate`. `LocalDateTime`은 쓰지 않습니다 | 자동 |
| 5 | 테이블은 **Flyway 파일로만** 만듭니다. 이름은 `V{yyyyMMdd_HHmmss}__{할_일}.sql`. 이미 `dev`에 머지된 파일은 고치지 않습니다 | 자동 |
| 6 | 엔티티: enum은 `@Enumerated(EnumType.STRING)`, 연관 관계는 `fetch = LAZY`, setter 없음(`@Setter`·`@Data` 금지), `BaseTimeEntity` 상속 | 자동 (상속은 리뷰) |
| 7 | 요청·응답은 **`record`**로 만들고 엔티티를 그대로 내보내지 않습니다. 목록은 `{ "items": [...] }` | 리뷰 |
| 8 | 에러는 기능별 **`ErrorCode` enum + `BusinessException`**. 컨트롤러에서 try/catch로 에러 응답을 만들지 않습니다 | 코드 이름 중복은 자동 |
| 9 | `@Transactional`은 **서비스에만**. 토스·Gemini·LiveKit 호출은 트랜잭션 **밖에서** | 컨트롤러는 자동 |
| 10 | 로그에 비밀번호, 토큰, 채팅·AI 입력·하루 기록 내용을 남기지 않습니다. `System.out.println` 대신 `log` | `System.out`은 자동 |
| 11 | 비밀값은 `.env`에만 둡니다. 새로 추가하면 `.env.example`에 **이름만** 적습니다 | 리뷰 |
| 12 | 프론트: API는 **`apiClient`로만** 부르고(`axios` 직접 금지), `any`를 쓰지 않습니다 | 자동 |
| 13 | 프론트: 서버 데이터는 **TanStack Query**로만 다루고 Zustand에 복사하지 않습니다. 날짜 문자열은 `toDateString()`으로 만듭니다 (`toISOString()` 금지) | 리뷰 |
| 14 | 커밋 전에 코드 모양을 정렬합니다 (아래 명령) | 자동 |

**커밋 전에 돌릴 것**

```bash
# 백엔드 (backend/ 에서). Docker Desktop이 켜져 있어야 테스트가 돕니다.
./gradlew spotlessApply   # 코드 모양 자동 정렬
./gradlew build           # 테스트 + 규칙 검사 (CI와 같음)

# 프론트 (frontend/ 에서)
npm run format            # 코드 모양 자동 정렬
npm run typecheck && npm run lint
```

---

<a id="roles"></a>
## 2. 역할 분담

7명이 기능별로 나눠 맡습니다. 기능은 두 묶음(1팀 섬·실시간·채팅, 2팀 일정·AI·관리자·상점)으로 나뉘고 묶음마다 팀장이 PR을 검토합니다 ([CONTRIBUTING.md의 묶음과 팀장](CONTRIBUTING.md#묶음과-팀장)). 담당자는 [CONTRIBUTING.md](CONTRIBUTING.md)의 기능 담당 표에, 이니셜은 같은 문서의 팀원 이니셜 표에 있고, 각 기능의 설계(규칙, 테이블, API, 에러 코드)는 [specs/](specs/README.md)에 있습니다.

| 담당 | 맡는 일 | 시작 시점 |
|---|---|---|
| **팀장**<br>hodogu-021025 | **로그인 전체**(가입, 로그인, 재발급, 구글 로그인·연결, 내 정보·설정, 탈퇴, 정지·강제 로그아웃의 토큰 처리)<br>**3D 장면**(지형, 카메라, 충돌, 센서, 모바일 조이스틱, 섬지기 모델과 산책, 에셋)<br>**3D에서 각 기능으로 이어지는 연동과 화면 배치**([아래](#integration))<br>**배포 인프라**(배포: AWS 구성, Dockerfile, 배포 워크플로, 배포 후 확인·되돌리기, 원본 비밀 헤더 필터, CloudFront Function, 요금 알림) | 1단계: 로그인, 3D 기본 장면, 첫 배포 |
| **donggu1121** | **섬과 멤버**(내 섬 생성, 닉네임·링크 초대, 초대 링크 화면, 나가기·내보내기, 섬 테마 적용 API, `IslandFacade.requireMember`)<br>**호출 횟수 제한 공통 기능**(사용자 IP 판별 포함. 로그인·초대 링크·AI·신고·문의·채팅이 함께 씀) | 1단계: 호출 제한, 가입 이벤트(`UserSignedUpEvent`)를 받아 내 섬을 만드는 리스너, 멤버 확인<br>2단계: 초대·나가기 |
| **kpj9218** | **실시간 동기화**(STOMP 설정, 세션 규칙, 섬 입장·접속자·좌표 동기화와 접속자 스토어(프론트는 `features/world/sync/`), 알림 채널, 프론트 STOMP 클라이언트, 오늘 접속자 수)<br>→ **음성·화상**(4단계) | 2단계 → 4단계 |
| **weenybeeny03** | **채팅**(전체·근접 말풍선·귓속말, 기록 조회, 금칙어, 연속 전송 제한, 채팅창·말풍선 훅)<br>**신고·경고**(신고 화면, 관리자 신고 처리, 경고 배너, 경고 3회면 7일 정지)<br>**채팅 관리**(메시지 가리기, 금칙어 관리) | 2단계 |
| **fhxjzk** | **캘린더**(일정 CRUD, 권한, 실시간 갱신, 캘린더 모달)<br>**하루 기록**<br>**여행 계획**(카카오맵) | 3단계, 여행 계획은 3단계 뒤 |
| **DOHYEON0330** | **AI 섬지기**(음성 인식, AI 창, 초안·조회 API, 호출 기록, AI 사용량 화면)<br>**관리자 기본**(`/admin` 화면 틀, 대시보드, 회원 검색·정지·해제, 조치 이력) | AI: 1단계부터 일정 API 없이 시작 가능<br>관리자: 1단계 인증 뒤 |
| **Leedong77** | **결제와 상점**(지갑, 토스 충전, 아이템·테마 구매, 환불, 상점 화면, 결제·재화 관리 화면)<br>**문의·공지**(사용자 화면과 관리자 화면) | 1단계: 지갑 테이블과 가입 이벤트(`UserSignedUpEvent`)를 받아 지갑을 만드는 리스너(가장 먼저)<br>그 뒤: 상점·문의·공지 병행 |

### 담당끼리 맞물리는 곳
먼저 약속해 둬야 다른 사람을 기다리지 않습니다. 주는 쪽은 자기 기능의 공개 클래스(백엔드 `XxxFacade`, 프론트 `index.ts`)로 내보냅니다 ([공통 코드 규칙](#code-rules)).

| 맞물리는 곳 | 주는 쪽 | 받는 쪽 |
|---|---|---|
| 회원가입 때 내 섬·지갑 만들기 | 팀장(로그인)이 `UserSignedUpEvent` 발행 | donggu1121·Leedong77이 각자 리스너로 받아 내 섬·지갑을 만듦 ([specs/users.md](specs/users.md#signup-event)) |
| 섬 멤버 확인 | donggu1121(`IslandFacade.requireMember`) | kpj9218, weenybeeny03, fhxjzk, DOHYEON0330 |
| STOMP 연결 인증 | kpj9218, 팀장 함께 (CONNECT 때 Access Token 검증) | 모두 |
| 정지 | DOHYEON0330(관리자 정지 API) → 팀장(남은 토큰 막기) | weenybeeny03(신고 처리에서 정지 고르기) |
| 관리자 화면 틀 | DOHYEON0330 | weenybeeny03(신고·채팅 관리), Leedong77(결제·재화, 문의·공지) |
| 대시보드 숫자 | donggu1121(섬 수), kpj9218(오늘 접속자), weenybeeny03(미처리 신고), Leedong77(미처리 문의), DOHYEON0330(AI 호출) | DOHYEON0330(대시보드) |
| 섬 테마 | Leedong77(구매) → donggu1121(적용 API) | 팀장(3D에 색 입히기) |
| 탈퇴 때 지우기 | donggu1121(내 섬), Leedong77(지갑·아이템), fhxjzk(하루 기록) | 팀장(탈퇴) |
| 호출 횟수 제한 | donggu1121 | 팀장(로그인·가입), donggu1121(초대 링크), weenybeeny03(채팅·신고), DOHYEON0330(AI), Leedong77(문의), fhxjzk(일정·여행 만들기) |

<a id="integration"></a>
### 3D 연동 지점 (팀장)
기능 담당은 자기 폴더 안에서 화면과 API만 만들고, 3D 화면에 붙이는 일은 팀장이 합니다. 그래서 기능 담당은 3D 코드를 몰라도 됩니다. 3D에 붙기 전에는 각자 화면을 임시 주소(예: `/dev/calendar`)에서 띄워 보며 개발합니다.

| 3D 쪽 (팀장) | 이어지는 기능 | 그 담당이 내보낼 것 |
|---|---|---|
| 게시판 센서 | 캘린더 (fhxjzk) | 캘린더 모달 컴포넌트 (열림 여부와 닫기만 받음). 여행 탭이 열리면 3D를 멈추라고 알려 주기 |
| 섬지기 NPC 센서, AI 버튼 | AI 섬지기 (DOHYEON0330) | AI 창 컴포넌트 |
| 아바타 머리 위 말풍선·이름표, 오른쪽 아래 채팅창 자리 | 채팅 (weenybeeny03) | 아바타별 최근 메시지를 읽는 훅, 채팅창 컴포넌트 |
| 내 아바타 좌표 보내기(매 프레임 보내기 함수를 부름), 다른 아바타 그리기 | 실시간 동기화 (kpj9218) | `features/world/sync/`의 접속자 목록·좌표 스토어와 좌표를 보내는 함수. 백엔드 `world` 패키지와 이름을 맞춰 `world` 안에 두므로 `index.ts`로 내보내지 않고 바로 씀. 보내는 간격·멈출 때 바로 보내기·`seq`는 보내기 함수가 처리 |
| 화면 구석 [섬 관리] 버튼 | 섬 (donggu1121) | 섬 관리 모달 (열림 여부, 처음 보여 줄 섬, 닫기만 받음) |
| 다른 아바타 머리 위 닉네임 | 섬 (donggu1121) | 섬 정보·멤버를 읽는 훅 (`useIsland`, 실시간 메시지에는 닉네임이 없음) |
| 섬 테마 색 입히기 | 섬 (donggu1121) | 섬 입장 때 받은 테마 이름 |
| 가까운 사람 거리 계산 (4단계) | 음성·화상 (kpj9218) | 좌표를 넘겨받아 가까운 사람의 소리를 받고 끊는 함수 (`updateProximity`, 좌표를 읽기만 함) |
| 연설 단상의 회의, 회의 구도 (`specs/world.md` "회의 구도") | 캘린더 (fhxjzk), 음성·화상 (kpj9218) | 다른 화면에 끼워 넣는 캘린더 (`CalendarEmbed`: 섬 번호, 접어 달라는 알림, 쓰던 내용 알림만 받음), 한 사람의 영상 (`MemberVideo`)과 말하는지 (`useIsSpeaking`) |
| 상점·설정·알림 버튼 자리 | 상점(Leedong77), 로그인(팀장), 알림(kpj9218) | 각 화면 컴포넌트 |

- **좌표 스토어의 쓰고 읽는 쪽을 나눕니다.** 다른 사람들의 좌표는 kpj9218(`world/sync`)만 쓰고 팀장(그리는 쪽)은 읽기만 합니다. 내 좌표는 팀장의 `MyAvatar`가 매 프레임 kpj9218의 보내기 함수(`reportMyPose`)에 넘기기만 하고, 보낼지와 언제 보낼지는 보내기 함수가 정합니다. 실시간 연결은 섬 화면이 로그인 기능의 `useRealtimeConnection`으로 한 곳에서만 켜고, `world/sync`는 켜진 연결을 씁니다.
- 화면 위에 뜨는 버튼과 창의 배치(어디에 무엇이 뜨는지), 모바일 상호작용 버튼도 팀장 몫입니다.
- **3D 위에 띄우는 창은 `role="dialog"`와 `aria-modal="true"`를 답니다.** 그러면 창이 떠 있는 동안 아바타 이동과 3D 키(게시판 앞 F 등)가 쉽니다. 닫힌 창은 숨기지 말고 그리지 않습니다(`if (!open) return null`). 숨기기만 하면 계속 떠 있는 것으로 봅니다. 창이 떠 있는 동안 3D 화면이 뒤의 버튼을 `inert`로 막아서 Tab은 창 안으로 갑니다. 창을 만드는 담당은 3D 코드를 고치지 않아도 됩니다.

### 나중에 정할 것
- **관리자 3순위**: 맞닿은 사람에게 붙입니다. 섬 조회는 donggu1121, 접속 세션·강제 종료는 kpj9218, 권한 부여·회수는 DOHYEON0330과 팀장. 이용약관·전체 알림·에러 로그·탈퇴 분석은 여유가 있을 때 정합니다.
- **통합 테스트와 발표 준비**: 모두 함께 합니다.

---

<a id="howto"></a>
## 3. 기능 하나 만드는 순서

예시로 "섬 메모" 기능을 만든다고 가정합니다 (실제 기능이 아니라 설명용입니다). 아래 코드는 모두 이 프로젝트에서 컴파일과 테스트, 규칙 검사를 통과한 것입니다. 자기 기능을 만들 때 이름만 바꿔 따라 쓰면 됩니다.

### 백엔드

패키지는 이렇게 나눕니다. **기능 패키지 바로 아래에는 다른 기능에 공개할 것만** 둡니다.

```
com.haruisland.memo
├─ MemoFacade.java          다른 기능이 부르는 유일한 입구
├─ controller/              API
├─ service/                 규칙과 트랜잭션
├─ domain/                  엔티티, enum, 에러 코드
├─ repository/              DB 접근
└─ dto/                     요청·응답 record
```

**① 테이블: Flyway 파일** (`backend/src/main/resources/db/migration/`)

<details>
<summary>V20261203_153012__create_memos.sql</summary>

```sql
CREATE TABLE memos (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    island_id  BIGINT       NOT NULL,
    author_id  BIGINT       NOT NULL,
    content    VARCHAR(200) NOT NULL,
    status     VARCHAR(20)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_memos_status CHECK (status IN ('ACTIVE', 'ARCHIVED'))
);

CREATE INDEX idx_memos_island_id ON memos (island_id, id);
```

</details>

- 파일 이름의 시각은 파일을 만드는 지금 시각으로 씁니다. `id`는 `BIGINT GENERATED ALWAYS AS IDENTITY`, 시각은 `TIMESTAMPTZ`, enum은 `VARCHAR`.
- 제약 이름은 `ck_`·`uk_`·`fk_`·`idx_` + 테이블 + 컬럼으로 붙입니다.

**② 엔티티와 enum** (`domain/`)

<details>
<summary>Memo.java</summary>

```java
package com.haruisland.memo.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "memos")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Memo extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "island_id", nullable = false)
    private Long islandId;

    @Column(name = "author_id", nullable = false)
    private Long authorId;

    @Column(nullable = false, length = 200)
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemoStatus status;

    public Memo(Long islandId, Long authorId, String content) {
        this.islandId = islandId;
        this.authorId = authorId;
        this.content = content;
        this.status = MemoStatus.ACTIVE;
    }

    public boolean isWrittenBy(Long userId) {
        return authorId.equals(userId);
    }

    public void changeContent(String content) {
        this.content = content;
    }
}
```

</details>

- `BaseTimeEntity`를 상속하면 `created_at`, `updated_at`이 자동으로 채워집니다.
- 값은 `changeContent(...)`처럼 뜻이 있는 메서드로만 바꿉니다. setter를 두지 않습니다.

**③ 에러 코드** (`domain/`)

<details>
<summary>MemoErrorCode.java</summary>

```java
package com.haruisland.memo.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum MemoErrorCode implements ErrorCode {
    MEMO_NOT_FOUND(HttpStatus.NOT_FOUND, "메모를 찾을 수 없습니다"),
    MEMO_FORBIDDEN(HttpStatus.FORBIDDEN, "작성자만 고칠 수 있습니다");

    private final HttpStatus status;
    private final String message;
}
```

</details>

- `@Accessors(fluent = true)`가 있어야 `status()`, `message()`가 만들어집니다. 빠뜨리면 컴파일되지 않습니다.
- 코드 이름은 다른 기능과 겹치면 안 됩니다 (테스트가 확인). 새 코드는 [specs/errors.md](specs/errors.md)에도 적습니다.

**④ 리포지토리와 요청·응답** (`repository/`, `dto/`)

<details>
<summary>MemoRepository.java, MemoRequest.java, MemoResponse.java, MemoListResponse.java</summary>

```java
package com.haruisland.memo.repository;

import com.haruisland.memo.domain.Memo;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemoRepository extends JpaRepository<Memo, Long> {

    List<Memo> findByIslandIdOrderByIdDesc(Long islandId);

    long countByIslandId(Long islandId);
}

// ------------------------------------------------------------
package com.haruisland.memo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MemoRequest(@NotBlank @Size(max = 200) String content) {}

// ------------------------------------------------------------
package com.haruisland.memo.dto;

import com.haruisland.memo.domain.Memo;
import java.time.Instant;

public record MemoResponse(Long id, Long authorId, String content, Instant createdAt) {

    public static MemoResponse from(Memo memo) {
        return new MemoResponse(memo.getId(), memo.getAuthorId(), memo.getContent(), memo.getCreatedAt());
    }
}

// ------------------------------------------------------------
package com.haruisland.memo.dto;

import java.util.List;

/** 목록은 배열을 그대로 주지 않고 items로 감싼다. */
public record MemoListResponse(List<MemoResponse> items) {}
```

</details>

- 입력값 검사(`@NotBlank`, `@Size`)는 요청 record에 붙입니다. 목록 응답은 `items`로 감쌉니다.

**⑤ 서비스** (`service/`)

<details>
<summary>MemoService.java</summary>

```java
package com.haruisland.memo.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.island.IslandFacade;
import com.haruisland.memo.domain.Memo;
import com.haruisland.memo.domain.MemoErrorCode;
import com.haruisland.memo.dto.MemoListResponse;
import com.haruisland.memo.dto.MemoRequest;
import com.haruisland.memo.dto.MemoResponse;
import com.haruisland.memo.repository.MemoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemoService {

    private final MemoRepository memoRepository;
    private final IslandFacade islandFacade;

    @Transactional(readOnly = true)
    public MemoListResponse list(Long islandId, Long userId) {
        islandFacade.requireMember(islandId, userId);
        return new MemoListResponse(memoRepository.findByIslandIdOrderByIdDesc(islandId).stream()
                .map(MemoResponse::from)
                .toList());
    }

    @Transactional
    public MemoResponse create(Long islandId, Long userId, MemoRequest request) {
        islandFacade.requireMember(islandId, userId);
        Memo memo = memoRepository.save(new Memo(islandId, userId, request.content()));
        return MemoResponse.from(memo);
    }

    @Transactional
    public MemoResponse update(Long islandId, Long memoId, Long userId, MemoRequest request) {
        islandFacade.requireMember(islandId, userId);
        Memo memo = memoRepository
                .findById(memoId)
                .filter(found -> found.getIslandId().equals(islandId))
                .orElseThrow(() -> new BusinessException(MemoErrorCode.MEMO_NOT_FOUND));
        if (!memo.isWrittenBy(userId)) {
            throw new BusinessException(MemoErrorCode.MEMO_FORBIDDEN);
        }
        memo.changeContent(request.content());
        return MemoResponse.from(memo);
    }
}
```

</details>

- 섬에 속한 데이터를 다루는 메서드는 **맨 먼저 `islandFacade.requireMember`**를 부릅니다.
- 규칙을 어긴 요청은 `throw new BusinessException(에러코드)`. 응답으로 바꾸는 일은 공통 처리기가 합니다.
- 조회만 하면 `@Transactional(readOnly = true)`.

**⑥ 컨트롤러** (`controller/`)

<details>
<summary>MemoController.java</summary>

```java
package com.haruisland.memo.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.memo.dto.MemoListResponse;
import com.haruisland.memo.dto.MemoRequest;
import com.haruisland.memo.dto.MemoResponse;
import com.haruisland.memo.service.MemoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/islands/{islandId}/memos")
public class MemoController {

    private final MemoService memoService;

    @GetMapping
    MemoListResponse list(@PathVariable Long islandId, @AuthenticationPrincipal AuthUser user) {
        return memoService.list(islandId, user.userId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    MemoResponse create(
            @PathVariable Long islandId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody MemoRequest request) {
        return memoService.create(islandId, user.userId(), request);
    }

    @PatchMapping("/{memoId}")
    MemoResponse update(
            @PathVariable Long islandId,
            @PathVariable Long memoId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody MemoRequest request) {
        return memoService.update(islandId, memoId, user.userId(), request);
    }
}
```

</details>

- 로그인한 사용자는 `@AuthenticationPrincipal AuthUser user`로 받습니다. 생성은 `201`.
- 컨트롤러는 서비스만 부릅니다. 리포지토리를 직접 쓰지 않고, `@Transactional`도 붙이지 않습니다.

**⑦ 다른 기능에 공개할 것** (기능 패키지 바로 아래)

<details>
<summary>MemoFacade.java</summary>

```java
package com.haruisland.memo;

import com.haruisland.memo.repository.MemoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 다른 기능이 메모 기능을 쓸 때 부르는 유일한 입구. */
@Component
@RequiredArgsConstructor
public class MemoFacade {

    private final MemoRepository memoRepository;

    @Transactional(readOnly = true)
    public long countByIsland(Long islandId) {
        return memoRepository.countByIslandId(islandId);
    }
}
```

</details>

- 다른 기능이 필요로 하는 것만 메서드로 엽니다. 엔티티나 리포지토리를 그대로 넘기지 않습니다.
- 다른 담당이 내 기능을 기다리고 있다면, **메서드 모양(이름, 인자, 반환)부터 먼저 PR로 올립니다.**

**⑧ 테스트** (`backend/src/test/java/com/haruisland/memo/`)

<details>
<summary>MemoApiTest.java</summary>

```java
package com.haruisland.memo;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.island.IslandFacade;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class MemoApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MutableClock clock;

    // 다른 기능(섬)이 아직 없거나, 그 기능과 상관없이 내 기능만 확인하고 싶을 때 가짜로 바꾼다.
    @MockitoBean
    IslandFacade islandFacade;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    @WithAuthUser(userId = 7)
    @DisplayName("섬원이 메모를 쓰면 201과 만든 메모를 돌려준다")
    void create() throws Exception {
        clock.fixAt(Instant.parse("2026-12-03T10:00:00Z"));

        mockMvc.perform(post("/api/islands/1/memos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\": \"장 보기\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.authorId").value(7))
                .andExpect(jsonPath("$.createdAt").value("2026-12-03T10:00:00Z"));

        mockMvc.perform(get("/api/islands/1/memos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].content").value("장 보기"));
    }

    @Test
    @WithAuthUser
    @DisplayName("내용이 비어 있으면 400이고 어느 입력칸인지 알려 준다")
    void rejectsBlankContent() throws Exception {
        mockMvc.perform(post("/api/islands/1/memos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("content"));
    }

    @Test
    @WithAuthUser
    @DisplayName("섬원이 아니면 거부한다")
    void rejectsNonMember() throws Exception {
        doThrow(new BusinessException(CommonErrorCode.ACCESS_DENIED))
                .when(islandFacade)
                .requireMember(any(), any());

        mockMvc.perform(get("/api/islands/1/memos")).andExpect(status().isForbidden());
    }
}
```

</details>

- `@IntegrationTest`: 실제 PostgreSQL·Redis로 앱을 띄웁니다. Flyway 파일이 틀리면 여기서 걸립니다.
- `@WithAuthUser(userId = 7)`: 로그인한 요청을 만듭니다 (Spring의 `@WithMockUser`는 쓰지 않습니다).
- **회원 번호를 고정해서 SQL로 넣을 때**는 테스트 클래스마다 다른 백 단위 번호대(예: 9601~9699)를 씁니다. 같은 테스트 DB를 여러 테스트가 함께 쓰므로, 번호가 겹치면 테스트 순서에 따라 `users_pkey` 충돌로 실패합니다. 쓰기 전에 `grep -rn "static final long" backend/src/test`로 겹치지 않는지 확인합니다. `@Transactional` 없이 실제로 커밋하는 테스트는 `@AfterEach`에서 넣은 행을 지웁니다.
- `MutableClock.fixAt(...)`: 시각을 고정합니다. 테스트가 끝나면 `reset()`.
- `@MockitoBean`: 아직 없는 다른 기능이나 외부 서비스(토스, Gemini, LiveKit)를 가짜로 바꿉니다. **테스트는 실제 외부 서비스를 부르지 않습니다.**

### 프론트

```
src/features/memo
├─ index.ts        다른 기능에 공개할 것만 내보냄
├─ api.ts          API 함수와 타입
├─ queries.ts      TanStack Query 훅과 쿼리 키
├─ MemoList.tsx    컴포넌트
└─ DevPage.tsx     개발용 화면 (/dev/memo)
```

<details>
<summary>api.ts</summary>

```ts
import { apiClient } from '@/shared/api'

export type Memo = {
  id: number
  authorId: number
  content: string
  createdAt: string
}

export async function fetchMemos(islandId: number): Promise<Memo[]> {
  // 목록 응답은 { items: [...] } 모양이다.
  const { data } = await apiClient.get<{ items: Memo[] }>(`/islands/${islandId}/memos`)
  return data.items
}

export async function createMemo(islandId: number, content: string): Promise<Memo> {
  const { data } = await apiClient.post<Memo>(`/islands/${islandId}/memos`, { content })
  return data
}
```

</details>

<details>
<summary>queries.ts</summary>

```ts
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { createMemo, fetchMemos } from './api'

// 쿼리 키는 한 파일에 모은다. 조회와 무효화가 같은 키를 쓰게 하기 위해서다.
export const memoKeys = {
  list: (islandId: number) => ['memos', islandId] as const,
}

export function useMemos(islandId: number) {
  return useQuery({
    queryKey: memoKeys.list(islandId),
    queryFn: () => fetchMemos(islandId),
  })
}

export function useCreateMemo(islandId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (content: string) => createMemo(islandId, content),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: memoKeys.list(islandId) }),
  })
}
```

</details>

<details>
<summary>MemoList.tsx</summary>

```tsx
import { getApiError } from '@/shared/api'
import { useCreateMemo, useMemos } from './queries'

export function MemoList({ islandId }: { islandId: number }) {
  const memos = useMemos(islandId)
  const createMemo = useCreateMemo(islandId)

  if (memos.isPending) return <p>불러오는 중</p>
  // 에러는 code로 분기하고, message는 화면에 보여 주기만 한다.
  if (memos.isError) return <p>{getApiError(memos.error)?.message ?? '불러오지 못했습니다'}</p>

  return (
    <section>
      <button onClick={() => createMemo.mutate('새 메모')} disabled={createMemo.isPending}>
        메모 추가
      </button>
      <ul>
        {memos.data.map((memo) => (
          <li key={memo.id}>{memo.content}</li>
        ))}
      </ul>
    </section>
  )
}
```

</details>

- `index.ts`에서 `export { MemoList } from './MemoList'`처럼 **공개할 것만** 내보냅니다.
- 화면은 `DevPage.tsx`에 붙여 `http://localhost:5173/dev/{기능}`에서 확인합니다. 3D 화면에 붙이는 일은 팀장이 합니다.
- 백엔드 API가 아직 없으면 `api.ts`의 함수가 정해진 모양의 가짜 데이터를 돌려주게 해 두고 화면부터 만듭니다.

---

<a id="code-rules"></a>
## 4. 규칙 상세

**패키지와 기능끼리 부르는 방법**

기본 패키지는 `com.haruisland`이고, 백엔드 패키지와 프론트 폴더(`src/features`)는 같은 이름을 씁니다.

| 이름 | 백엔드 | 프론트 |
|---|---|---|
| `auth` | 가입, 로그인, 토큰, 내 정보, 탈퇴 | 로그인·가입·설정 화면, Access Token 보관 |
| `island` | 섬, 멤버, 초대, 섬 테마 적용 | 섬 관리·초대 화면 |
| `world` | 섬 입장·퇴장, 좌표 (WebSocket) | 3D 장면, 아바타, 이동, 조이스틱, 섬지기 모델 |
| `calendar` | 일정, 여행 계획 | 캘린더 모달, 여행 탭과 카카오맵 |
| `chat` | 채팅, 근접 말풍선, 귓속말, 그리고 신고·경고·채팅 관리(메시지 가리기, 금칙어)의 사용자·관리자 API (`/api/reports`, `/api/me/warnings`, `/api/admin/reports`, `/api/admin/banned-words` 등) | 채팅창, 말풍선, 신고 화면, 경고 배너, 관리자 신고·채팅 관리 화면 |
| `media` | LiveKit 토큰, 방에서 내보내기 | 근접 음성·화상 |
| `ai` | 일정 초안, 일정 조회, 호출 기록 | AI 창, 음성 인식 |
| `shop` | 토스 충전, 지갑, 아이템·테마 구매 | 상점, 결제 화면 |
| `record` | 하루 기록 | 하루 기록 입력·표시 |
| `admin` | 관리자 화면 틀·대시보드·회원 관리·조치 이력, 그리고 문의·공지의 사용자·관리자 API (`/api/inquiries`, `/api/notices`) | `/admin` 화면 틀, 문의·공지 화면 |

- **패키지는 주소가 아니라 맡은 사람(묶음)으로 고릅니다.** 주소가 `/api/admin/...`이어도 그 기능을 맡은 사람의 패키지에 둡니다 (예: AI 사용량 `ai/controller/AdminAiUsageController`, 신고 처리는 `chat`). 관리자만 들어오는 것은 패키지가 아니라 주소(`/api/admin/**`)로 막습니다(`SecurityConfig`). 그래야 코드 오너(같은 묶음)가 리뷰합니다. 관리자 화면에 붙일 화면은 자기 기능 폴더에 만들어 `index.ts`로 내보내고, `features/admin/sections.tsx`에서 붙입니다.
- 여러 기능이 같이 쓰는 것은 백엔드 `common`, 프론트 `src/shared`에 둡니다. 특정 기능에만 필요한 코드는 두지 않습니다.
- **다른 기능의 하위 패키지(`controller`, `service`, `repository`, `dto`)를 직접 쓰지 않습니다.** 기능끼리 얽히면 한쪽을 고칠 때 다른 쪽이 깨집니다. `XxxFacade`와 그것이 주고받는 record·이벤트만 씁니다.
  - 예: AI 일정 조회는 `CalendarFacade.findSchedules(islandId, from, to)`.
  - 다른 기능에 "무슨 일이 일어났다"를 알려야 할 때는 **이벤트**를 씁니다. 예: 회원가입은 `UserSignedUpEvent`를 발행하고, 섬·상점 기능이 각자 받아 내 섬·지갑을 만듭니다 ([받는 법](specs/users.md#signup-event)). 이벤트 record는 그 기능 패키지 바로 아래(공개 클래스 자리)에 둡니다.
  - 예외: 다른 기능의 **엔티티와 enum은 읽기용으로** 참조할 수 있습니다 (예: 일정의 작성자 `@ManyToOne(fetch = LAZY) User`). 다른 기능의 엔티티에서 부를 수 있는 것은 **조회 메서드(get·is·has·display로 시작)뿐**이고, 만들거나 값을 바꾸는 메서드와 그 기능의 리포지토리는 쓰지 않습니다 (규칙 검사가 막음).
- **섬 멤버 확인을 각자 만들지 않습니다.** 확인 방법이 여러 벌이면 한 곳만 빠뜨려도 남의 섬이 열립니다.

**ID**
- 기본 키는 `BIGINT` 자동 증가입니다. SQL은 `id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY`, 엔티티는 `Long` + `@GeneratedValue(strategy = GenerationType.IDENTITY)`.
- 번호가 드러나도 괜찮습니다. 남의 섬·일정에 접근할 수 있는지는 번호가 아니라 서버의 권한 확인으로 막습니다.
- 추측할 수 없어야 하는 값(초대 토큰, 주문 ID)은 ID와 따로 무작위 값을 만듭니다.

**시간**

| 종류 | DB | 자바 | API (JSON) |
|---|---|---|---|
| 시각 (일정 시작·끝, 결제·정지 시각, 만든·고친 시각) | `timestamptz` | `Instant` | ISO 8601, UTC: `"2026-12-03T10:00:00Z"` |
| 날짜만 (종일 일정, 하루 기록 날짜) | `date` | `LocalDate` | `"2026-12-03"` |

- `AppTime`을 주입받아 `now()`(현재 시각), `today()`(한국 날짜의 오늘), `startOfDay(date)`(그 날 0시)를 씁니다. 서버·DB·컨테이너의 시간대가 UTC라서, `LocalDate.now()`를 직접 부르면 한국 시간 오전 0~9시에 하루 전 날짜가 나옵니다.
- Redis 키에 날짜를 넣을 때(`dau:{yyyyMMdd}`, `ai:calls:{yyyyMMdd}`)와 "하루 N번" 제한도 `AppTime.today()`를 씁니다.
- 정해진 시각에 도는 작업은 `@Scheduled(cron = "...", zone = "Asia/Seoul")`처럼 **시간대를 꼭 적습니다.** 적지 않으면 "매일 새벽 4시" 작업이 한국 시간 오후 1시에 돕니다.
- 서버는 시각을 UTC(`Z`)로 보내고, 프론트는 브라우저 현지 시간으로 보여 줍니다. 서버가 받는 시각은 시간대가 붙은 값만 받고, `"2026-12-03T19:00:00"`처럼 시간대가 없으면 `400 INVALID_INPUT`입니다.
- **종일 일정은 날짜로 저장**하고, 끝 날짜는 포함하지 않습니다 (12월 3일 하루짜리는 `startDate=2026-12-03`, `endDate=2026-12-04`). 기간 조회의 `from`·`to`도 날짜이고 `to`는 포함하지 않습니다.
- 프론트에서 날짜 문자열을 `toISOString()`으로 만들지 않습니다. UTC 날짜가 나와서 오전 9시 전에는 전날이 됩니다. `@/shared/lib`의 `toDateString(date)`를 씁니다. 시각을 보낼 때는 `toISOString()`을 써도 됩니다.

**DB 마이그레이션 (Flyway)**
- 파일 이름: `V{yyyyMMdd_HHmmss}__{할_일}.sql` (예: `V20261203_153012__create_wallets.sql`). 일련번호(`V3__`)는 두 사람이 같은 번호를 만들기 쉬워서 쓰지 않습니다.
- **이미 `dev`에 머지된 파일은 고치지 않습니다.** 고치면 이미 적용한 DB에서 앱이 뜨지 않습니다. 바꿀 것이 있으면 새 파일을 만듭니다.
- CI가 파일 이름 형식, 머지된 파일을 고쳤는지, 새 파일의 시각이 `dev`의 가장 늦은 파일보다 늦은지 확인합니다. 마지막 검사에 걸리면 파일 이름의 시각만 지금으로 바꿔 다시 올립니다.
- **바로 전 버전 코드가 그대로 돌아갈 수 있게 씁니다.** 배포가 실패하면 앱만 이전 버전으로 되돌리고 DB는 그대로 두기 때문입니다.
  - 테이블·컬럼 **추가**는 괜찮습니다. 새 컬럼은 `NULL`을 허용하거나 `DEFAULT`를 줍니다.
  - **삭제나 이름 변경**은 두 번에 나눕니다. 먼저 그 컬럼을 쓰지 않는 코드를 배포하고, 다음 배포에서 지웁니다.
- 부분 unique 인덱스와 `CHECK` 제약은 JPA 애노테이션으로 만들 수 없으므로 SQL에 직접 쓰고(예: `CREATE UNIQUE INDEX ... WHERE status = 'PENDING'`), 통합 테스트로 확인합니다.
- 서비스가 돌아가는 데 필요한 기준 데이터(재화 패키지, 테마 아이템, 기본 금칙어)는 Flyway 파일로 넣습니다. 개발용 가짜 데이터는 넣지 않습니다.
- 로컬 DB가 꼬이면 `docker compose down -v`로 지우고 다시 띄웁니다. 로컬 DB에는 지켜야 할 데이터를 두지 않습니다.

**엔티티와 요청·응답**
- **enum은 이름(문자열)으로 저장합니다**: `@Enumerated(EnumType.STRING)`, 컬럼은 `varchar`. 붙이지 않으면 순서 번호로 저장돼서, 값 하나를 중간에 끼우기만 해도 기존 데이터의 뜻이 바뀝니다.
- `@ManyToOne`, `@OneToOne`은 모두 `fetch = FetchType.LAZY`. 목록처럼 연관 데이터가 함께 필요하면 fetch join이나 `@EntityGraph`로 한 번에 꺼내서, 행마다 쿼리가 하나씩 더 나가는 문제(N+1)를 막습니다. `local`에서는 SQL 로그가 켜져 있으니 화면 하나에 쿼리가 몇 번 나가는지 확인합니다.
- **엔티티를 API 응답으로 내보내지 않습니다.** 비밀번호 해시 같은 필드가 새거나 연관 관계를 따라 끝없이 직렬화됩니다. 요청·응답은 `record`로 만들고 이름은 `XxxRequest`, `XxxResponse`.
- Lombok은 `@Getter`, `@RequiredArgsConstructor`, `@NoArgsConstructor(access = AccessLevel.PROTECTED)`(엔티티), `@Builder`(생성자에만), `@Slf4j`만 씁니다. `@Setter`, `@Data`, `@AllArgsConstructor`, 엔티티의 `@ToString`·`@EqualsAndHashCode`는 쓰지 않습니다.
- 재화·금액은 정수(`long`, DB `bigint`)만 씁니다.
- 기본은 실제 삭제입니다. 남겨야 하는 경우(탈퇴 회원, 나간 섬원의 일정)는 [specs/](specs/README.md)에 적힌 대로만 합니다.

**트랜잭션**
- `@Transactional`은 서비스 계층에만 둡니다. 조회만 하면 `readOnly = true`.
- **외부 호출(토스, Gemini, LiveKit)은 트랜잭션 밖에서** 합니다. 응답을 기다리는 몇 초 동안 DB 연결을 붙잡으면 연결 10개가 금방 바닥나 다른 요청까지 멈춥니다.
- **돈이나 재화가 걸린 외부 호출은 우리 쪽 상태를 먼저 "처리 중"으로 커밋한 뒤에** 부릅니다. 환불이 그 예입니다: 재화를 먼저 회수해 커밋하고 → 토스 취소 → 실패하면 되돌립니다.
- 커밋된 뒤에만 해야 하는 일(WebSocket 끊기, LiveKit 내보내기, Redis 정리)은 [커밋 뒤 실행 규칙](#after-commit)을 따릅니다.
- 같은 클래스 안에서 `this.메서드()`로 부르면 `@Transactional`이 적용되지 않습니다. 트랜잭션 경계가 다르면 다른 클래스로 나눕니다.

**이름**

| 대상 | 규칙 | 예 |
|---|---|---|
| API 경로 | `/api/`로 시작, kebab-case, 버전(`/v1`) 없음. 여러 개인 것은 복수형, 하나뿐인 것은 단수, 조회·생성·수정·삭제로 표현하기 어려운 동작은 동사 | `/api/islands/{islandId}/schedules`, `/api/islands/{islandId}/theme`, `/api/me`, `/api/admin/payments/{id}/refund` |
| 경로·쿼리 변수, JSON 필드 | camelCase | `{islandId}`, `?before=&size=`, `startAt` |
| enum 값, WebSocket 메시지 `type` | UPPER_SNAKE_CASE | `"status": "PENDING"`, `"type": "MESSAGE"` |
| DB 테이블·컬럼 | snake_case, 테이블은 복수형 | `island_invites.created_at` |
| 환경변수 | UPPER_SNAKE_CASE | `GEMINI_API_KEY` |

**성공 응답**

데이터를 감싸지 않고 그대로 줍니다 (`{ data: ... }` 같은 겉 포장 없음). 성공했는지는 HTTP 상태로 판단합니다.

| 경우 | 상태 | 본문 |
|---|---|---|
| 조회, 수정 | `200` | 결과 객체 |
| 생성 | `201` | 만든 것 (id 포함) |
| 삭제처럼 돌려줄 것이 없음 | `204` | 없음 |

- 목록은 배열을 그대로 주지 않고 `{ "items": [...] }`로 줍니다. 나중에 `hasMore` 같은 값을 덧붙여도 프론트 코드가 깨지지 않습니다.
- 값이 없는 필드는 빼지 않고 `null`로 줍니다.

**예외와 입력 검증**
- 형식 검사(빈 값, 길이, 범위)는 요청 record에 Bean Validation을 붙이고 컨트롤러에서 `@Valid`. 권한·중복 같은 규칙은 서비스에서 `BusinessException`. 마지막 방어선은 DB 제약입니다.
- 아래는 공통 처리기가 알아서 [에러 응답 형식](#error-format)으로 바꿉니다. 직접 처리하지 않아도 됩니다.

| 상황 | 응답 |
|---|---|
| `@Valid` 실패, JSON 형식 오류, 시간대 없는 시각, 타입이 안 맞는 값, 빠진 파라미터 | `400 INVALID_INPUT` (입력칸 오류는 `fieldErrors` 포함) |
| 로그인하지 않은 요청 | `401 ACCESS_TOKEN_INVALID` |
| 없는 경로, 지원하지 않는 메서드 (로그인한 요청일 때) | `404 NOT_FOUND`, `405 METHOD_NOT_ALLOWED` |
| DB 제약 위반 | `409 CONFLICT`. 더 정확한 코드가 있으면 서비스에서 잡아 `BusinessException`으로 바꿈 |
| 예상하지 못한 예외 | `500 INTERNAL_ERROR`. 예외 메시지는 응답에 넣지 않고 로그에만 남김 |

- 여러 기능이 같이 쓰는 코드는 `CommonErrorCode`에 있습니다: `INVALID_INPUT`, `ACCESS_DENIED`, `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `CONFLICT`, `TOO_MANY_REQUESTS`, `INTERNAL_ERROR`.
- WebSocket(STOMP) 메시지 처리 중 예외는 `@MessageExceptionHandler`로 잡아 `/user/queue/errors`에 같은 `code`를 보냅니다.

**로그**
- `@Slf4j`의 `log`를 씁니다. 모든 로그 줄에 요청 ID가 자동으로 찍히고, 응답 헤더 `X-Request-Id`로도 나가서 사용자가 겪은 오류를 로그에서 바로 찾을 수 있습니다.
- 레벨: **ERROR**는 사람이 고쳐야 하는 것(5xx, 재시도 후에도 실패한 외부 호출), **WARN**은 예상했지만 눈여겨볼 것(외부 호출 재시도), **INFO**는 상태 변화(결제 승인·취소, 관리자 조치, 정지), **DEBUG**는 로컬에서만.
- **로그에 넣지 않는 것**: 비밀번호, Access·Refresh Token, 쿠키, `Authorization` 헤더, AI 입력 문장과 LLM 응답, 채팅 내용, 하루 기록 내용. 이메일은 앞 두 글자만 남기고 가립니다.

**설정과 비밀값**
- 프로필은 `local`(내 PC, 기본값), `test`(테스트), `prod`(운영)입니다.
- 설정 파일은 비밀값 없이 커밋하고, 비밀값은 `${GEMINI_API_KEY}`처럼 환경변수로만 받습니다. 로컬 값은 저장소 맨 위 폴더의 `.env`(커밋 안 함)에 넣고, **새 비밀값을 추가한 PR은 `.env.example`에 이름을 함께 추가합니다.**
- `application-test.yml`에는 가짜 값만 적습니다. 저장소가 Public이라 CI에는 비밀값이 없고, 그래도 테스트가 돌아야 합니다.
- 우리 앱 설정은 `app.` 아래에 두고(예: `app.ai.daily-limit`) 기능별 `@ConfigurationProperties` record로 읽습니다 (`common/config/AppProperties.java` 참고). 곳곳에서 `@Value`로 꺼내지 않습니다.
  - record에 `@Validated`를 붙이고 **형식이나 범위를 검사**합니다 (주소는 `@Pattern`, 숫자는 `@Positive`). 비어 있는지만 검사하면 안 됩니다: 환경변수가 빠지면 Spring은 `${JWT_SECRET}` 글자를 그대로 넣어서 `@NotBlank`를 통과합니다.
  - 중첩된 record 필드에는 `@Valid`를 붙여야 안쪽 값까지 검사됩니다.
- 프론트의 `VITE_`로 시작하는 환경변수는 **빌드 결과에 그대로 들어가 누구나 볼 수 있습니다.** 공개해도 되는 값(토스 클라이언트 키, 카카오맵 JavaScript 키)만 넣습니다.

**프론트**
- 다른 기능은 그 폴더의 `index.ts`가 내보낸 것만 씁니다 (`@/features/chat`). 같은 기능 안에서는 상대 경로로 가져옵니다.
- 서버 데이터는 TanStack Query 훅으로만 다룹니다. 쿼리 키는 기능마다 한 파일에 모읍니다.
- Zustand에는 화면 상태만 둡니다 (모달 열림, 조이스틱 입력, 접속자 좌표처럼 WebSocket으로 자주 바뀌는 값). 서버에서 받은 일정·섬 정보를 Zustand에 복사하지 않습니다.
- WebSocket으로 받은 서버 데이터는 TanStack Query 캐시에 반영합니다. 채팅은 새 메시지를 같은 쿼리 캐시에 붙이고(`setQueryData`), 일정은 알림을 받으면 다시 불러옵니다(`invalidateQueries`).
- **3D 화면에서 매 프레임 바뀌는 값은 React 상태로 다루지 않습니다.** `useFrame` 안에서 `setState`나 Zustand `set`을 부르면 초당 60번 다시 그립니다. 좌표는 ref에 두고, 스토어 값은 구독하지 않고 `useStore.getState()`로 읽습니다.
- 컴포넌트 파일은 PascalCase(`CalendarModal.tsx`), 훅은 `use`로 시작합니다.
- 받는 중·처리 중 표시는 `@/shared/ui`의 `HaruLoader` 하나로 합니다 ("불러오는 중…"·"저장하는 중…" 같은 문구를 따로 쓰지 않음). 무엇을 기다리는지는 `label`로 화면 낭독기에 알리고, 버튼 안에서는 `size="inline"`, 색이 칠해진 버튼이면 `tone="onColor"`를 씁니다.
- 섬 위에 뜨는 창은 `@/shared/ui`의 `windowStyles`(틀·탭)와 `WindowHeader`(제목·[닫기])로 만듭니다. 창 안의 색은 `src/index.css`의 `--isle-*`를 쓰고 새 색을 적지 않습니다.

---

<a id="error-format"></a>
## 5. 에러 응답 형식

모든 기능의 에러 응답은 아래 형식을 공통으로 씁니다. 에러 코드는 기능마다 `ErrorCode` enum으로 만들고, 이름은 기능끼리 겹치면 안 됩니다 (테스트가 확인함). 새 코드를 만들면 [specs/errors.md](specs/errors.md)의 표에 추가합니다.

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
## 6. 커밋 뒤에 실행할 일

DB를 바꾼 뒤에 따라오는 Redis 정리, WebSocket 종료, 알림, LiveKit 내보내기는 **트랜잭션이 커밋된 뒤에만** 실행합니다. 서비스 메서드는 DB만 바꾸고 이벤트(예: `MemberSuspendedEvent`, `MemberWithdrawnEvent`, `IslandMemberRemovedEvent`, `RoleRevokedEvent`)를 발행하고, `@TransactionalEventListener(phase = AFTER_COMMIT)`가 받아서 처리합니다.
- 서비스 메서드 안에서 바로 부르면, 뒤에서 DB가 롤백됐는데 로그아웃·연결 종료만 먼저 일어나는 사고가 납니다 (정지되지 않았는데 쫓겨남).
- 반대로 커밋은 됐는데 Redis 처리가 실패할 수 있습니다. 리스너는 실패를 로그로 남기고 한 번 다시 시도합니다. 그래도 실패하면 **DB가 기준**이라 피해가 최대 30분(Access Token 수명)으로 끝납니다: 재발급은 DB의 정지·탈퇴 상태를 확인하고, 새 Access Token의 `role`은 DB에서 다시 읽기 때문입니다.
- 정지, 정지 해제, 권한 회수, 탈퇴, 섬 나가기·내보내기, 신고 처리(정지)에 모두 같은 방식을 씁니다.

---

<a id="preset"></a>
## 7. 이미 설정돼 있는 것

뼈대에 들어 있어서 따로 할 일이 없습니다. **바꿔야 할 것 같으면 팀장과 먼저 이야기합니다.**

| 설정 | 내용 |
|---|---|
| 보안 | 기본은 로그인 필요. 로그인 없이 여는 경로는 `SecurityConfig`의 목록에만 있음. `/api/admin/**`은 `ADMIN`만 |
| JPA | `open-in-view=false`(컨트롤러에서 지연 로딩 안 됨), `ddl-auto=validate`(로컬에서도 테이블 자동 생성 안 함), 묶음 조회 크기 100 |
| Flyway | 순서가 뒤집힌 파일도 적용(`out-of-order`), 되돌린 버전에서도 뜨게 하는 설정 |
| 시간 | DB 연결 시간대 UTC, 만든·고친 시각은 `AppTime`을 따름 |
| 에러 | 공통 예외 처리기, 보안 필터의 401·403, `/error`로 넘어온 오류까지 같은 형식 |
| 로그 | 요청 ID와 사용자 ID가 모든 로그 줄에 찍힘 |
| Redis | 응답은 2초까지만 기다리고, 연결이 끊긴 동안에는 기다리지 않고 바로 예외(`DataAccessException`)를 던짐. Redis 장애 때 통과시킬지 막을지는 기능이 정함 ([rate-limit.md](specs/rate-limit.md)) |
| 공개 주소 | Actuator는 `health`만, Swagger는 `local`에서만 |
| 로컬 `.env` | 저장소 맨 위 폴더의 `.env`를 백엔드가 읽음 (`backend/`에서 실행해도 읽힘) |
| 자동 검사 | 백엔드: Spotless, `ArchitectureRulesTest`(규칙 11개), 에러 코드 중복 검사, 마이그레이션 파일 검사. 프론트: 타입 검사, ESLint(기능 경계·`axios`·`any`), Prettier |
