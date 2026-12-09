# 회원 (users)

> **담당: 팀장** · 로그인 기능의 설계는 팀장이 관리하고, 이 문서에는 **다른 기능이 회원을 가리키거나 보여 줄 때 알아야 할 것**만 적습니다. 코드 규칙은 [CONVENTIONS.md](../CONVENTIONS.md)에 있습니다.

## 다른 기능에서 회원을 가리킬 때

- **테이블**: 회원을 가리키는 컬럼은 `BIGINT NOT NULL REFERENCES users (id)`로 만듭니다. 이름은 `user_id`, 또는 역할에 맞게 `author_id`, `sender_id`처럼 붙입니다.
- **엔티티**: 읽기용 연관 관계로만 참조합니다. 부를 수 있는 것은 조회 메서드(`getId()`, `getStatus()`, `displayName()`처럼 get·is·has·display로 시작)뿐이고, 회원을 만들거나 값을 바꾸는 메서드, `UserRepository`는 쓰지 않습니다. 둘 다 규칙 검사가 막습니다.
  ```java
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "author_id", nullable = false)
  private User author;
  ```
  id만 필요하면 연관 관계 없이 `@Column(name = "author_id") private Long authorId;`로 둬도 됩니다.
- **회원은 지워지지 않습니다.** 탈퇴하면 같은 행이 남고 이메일·비밀번호·닉네임만 비워집니다. 그래서 외래 키가 깨지지 않고, 내 기능의 기록을 따로 지울 필요도 없습니다. 탈퇴 때 지워야 하는 데이터가 따로 있는 기능(섬, 지갑, 하루 기록)은 [CONVENTIONS.md의 맞물리는 곳](../CONVENTIONS.md#roles)에 있습니다.

<a id="signup-event"></a>
## 회원이 가입했을 때 할 일이 있으면 (가입 이벤트)

회원가입(자체 가입, 구글 가입)은 회원을 저장한 직후 **`UserSignedUpEvent(userId, nickname)`**를 발행합니다. 가입 때 함께 만들어야 하는 것(donggu1121의 내 섬, Leedong77의 지갑)은 각 기능이 이 이벤트를 받아 만듭니다. 로그인 기능은 섬·상점 코드를 부르지 않습니다.

```java
package com.haruisland.shop.service;

import com.haruisland.auth.UserSignedUpEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class WalletOnSignup {

    private final WalletService walletService;

    // 가입과 같은 트랜잭션에서 바로 실행된다. 여기서 예외가 나면 가입도 취소된다.
    @EventListener
    void createWallet(UserSignedUpEvent event) {
        walletService.createWallet(event.userId());
    }
}
```

- **`@EventListener`를 씁니다.** `@TransactionalEventListener`(커밋 뒤 실행)를 쓰면 가입은 됐는데 지갑·섬이 없는 회원이 생길 수 있습니다.
- 리스너 안에서 예외가 나면 가입 전체가 취소됩니다. 그래서 리스너는 빠르고 실패하지 않을 일만 합니다 (외부 서비스 호출 금지).
- 리스너는 서비스를 부르고, 서비스 메서드에는 `@Transactional(propagation = Propagation.MANDATORY)`를 붙입니다. 가입 트랜잭션 밖에서 불리면 바로 실패해서, 가입과 따로 커밋되는 일을 막습니다.
- **지갑처럼 기본 키를 직접 정하는 엔티티**(`user_id`가 PK)는 `Persistable`을 구현해 `isNew()`를 알려 줍니다 (예: 만든 시각이 없으면 새 엔티티). 그러지 않으면 `save()`가 INSERT 대신 merge를 해서, 같은 회원에게 다시 만들 때 에러 없이 **기존 잔액이 0으로 덮입니다.** 자동 증가 id를 쓰는 엔티티(내 섬 등)는 해당하지 않습니다.
- 테스트에서는 이벤트를 직접 발행해 확인합니다: `ApplicationEventPublisher`를 주입받아 `publishEvent(new UserSignedUpEvent(userId, "닉네임"))`.
- 가입 API가 머지되기 전에도 이 리스너는 만들고 테스트할 수 있습니다. 가입 API가 들어오면 따로 연결할 것 없이 바로 동작합니다.

## 이름을 화면에 보여 줄 때

- **`user.displayName()`**을 씁니다. 탈퇴한 회원이면 `"탈퇴한 사용자"`, 아니면 닉네임을 돌려줍니다.
- `user.getNickname()`을 직접 쓰면 탈퇴한 회원에서 `null`이 나옵니다.
- "나간 섬원"처럼 기능마다 다른 표시는 각 기능에서 정합니다 (예: 일정 작성자가 지금 섬원이 아니면 "나간 섬원").

## 테이블 구조

| 컬럼 | 내용 |
|---|---|
| `id` | `BIGINT` 자동 증가 |
| `email` | 자체 가입 회원의 로그인 ID. 소문자·앞뒤 공백 제거한 값만 저장. 구글로만 가입했거나 탈퇴했으면 `NULL` |
| `password_hash` | BCrypt 해시. 이메일과 항상 함께 있거나 함께 없음 |
| `nickname` | 2~12자, **완성형 한글·영문·숫자만** (DB 제약 `ck_users_nickname_chars`). 앞뒤 공백 제거와 NFC 정규화를 한 값. **대소문자를 무시하고 중복 불가** (`Minsu`와 `minsu`는 같은 닉네임). 화면에는 입력한 모양 그대로. 탈퇴하면 `NULL` |
| `role` | `USER` / `ADMIN` (`common.security.Role`) |
| `status` | `ACTIVE` / `SUSPENDED` / `WITHDRAWN` (`auth.domain.UserStatus`) |
| `suspended_until` | 정지 기한. 정지 상태일 때만 있음. 정지인데 비어 있으면 기한 없는 정지 |
| `withdrawn_at` | 탈퇴 시각 |
| `avatar_character` | 3D 섬의 아바타 캐릭터 모델 이름. 기본 `character-male-a` ([auth.md](auth.md#avatar)) |
| `avatar_pet` | 아바타를 따라다니는 펫 모델 이름. 펫이 없으면 `NULL`. 캐릭터·펫은 개인정보가 아니라서 탈퇴해도 비우지 않습니다 |
| `created_at`, `updated_at` | 만든·고친 시각 |

- 잘못된 상태(탈퇴했는데 닉네임이 남음, 정지가 아닌데 정지 기한이 있음 등)는 DB 제약이 막습니다.
- 다른 기능에서 닉네임으로 회원을 찾아야 하면(예: donggu1121의 닉네임 초대) 팀장에게 요청합니다. 팀장이 `AuthFacade`에 메서드를 엽니다. `UserRepository`는 로그인 기능 안에서만 씁니다.
- 비밀번호 해시는 엔티티 밖으로 꺼낼 수 없습니다 (getter 없음). 이메일은 개인 정보라 로그인 기능 밖에서는 화면에 보여 주지 않습니다.

### 연결된 소셜 계정 (`social_accounts`)

구글로 가입했거나 구글 계정을 연결한 회원의 구글 계정입니다 ([auth.md의 구글 로그인](auth.md#google-login)). 로그인 기능 안에서만 씁니다.

| 컬럼 | 내용 |
|---|---|
| `user_id` | 연결된 회원 |
| `provider` | `GOOGLE` (`auth.domain.SocialProvider`). 다른 제공자를 붙일 때 늘림 |
| `provider_user_id` | 구글의 사용자 고유 ID(`sub`). 구글 사용자는 이것으로 찾음 |
| `email` | 구글 계정 이메일. 화면 표시용이고 로그인·계정 찾기에 쓰지 않음. 구글이 주지 않으면 `NULL` |

- `(provider, provider_user_id)`가 unique라 구글 계정 하나는 회원 한 명에만 연결됩니다. 구글 가입이 동시에 두 번 들어오면 이 제약이 마지막에 막습니다.
- `(user_id, provider)`도 unique라 회원 한 명에게 구글 계정은 하나만 연결됩니다.
- `users.email`과는 다른 컬럼이라, 자체 가입 회원과 같은 이메일의 구글 계정이 따로 있어도 됩니다 (자동으로 합치지 않음).
