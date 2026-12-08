<a id="payment"></a>
# ⑦ 결제와 상점 (재화 → 아이템)

> **담당: Leedong77** · 팀장의 설계에서 이 기능 부분을 옮긴 문서입니다. 설계를 바꿔야 하면 팀장과 상의한 뒤 이 파일을 PR로 고칩니다. 코드 규칙은 [CONVENTIONS.md](../CONVENTIONS.md)에 있습니다.

프리미엄 이용권 대신 **재화를 사서, 재화로 추가 아이템을 사는** 구조로 갑니다. 돈이 오가는 곳(재화 충전)과 아이템을 사는 곳(재화 사용)을 나눠서, 토스 결제는 충전 한 곳에만 붙입니다. 테스트 모드라 실제 돈은 나가지 않습니다.

- **재화**: 이름은 팀에서 정합니다 (예: "조개"). 토스 테스트 결제로 **재화 패키지**(예: 조개 100개 = 1,000원)를 사면 지갑에 들어옵니다.
- **아이템**: 재화로 삽니다. 종류는 **섬 테마**(하늘·바다·조명 색 묶음. 섬장이 내 섬에 적용), **아바타 꾸미기**(모자, 옷 색 등. 다른 사람에게도 보임), **섬 꾸미기**(소품, 섬장이 내 섬에 놓음)입니다. 한 번 사면 계속 갖는 단건 아이템만 두고, 써서 없어지는 아이템은 두지 않습니다.
- **첫 아이템은 섬 테마로 시작합니다.** 놓을 위치를 저장할 필요가 없어서, 섬 꾸미기 배치 방식이 정해지기 전에도 충전 → 구매 → 적용 → 다른 섬원에게 보임까지 끝까지 확인할 수 있습니다. 처음에는 패키지 1개와 테마 2~3개(예: 노을, 밤바다)만 넣어 둡니다.
- 아바타·섬 꾸미기 아이템 목록·가격과 섬 꾸미기 배치 방식은 섬 꾸미기를 설계할 때 정합니다.

**지금 정해 둔 값** (DB 시드 `V20261204_142110__insert_shop_products.sql`)

| 구분 | 값 |
|---|---|
| 재화 이름 | 조개 |
| 재화 패키지 | 조개 100개 = 1,000원 |
| 섬 테마 | 노을 `sunset`, 밤바다 `night` (각 50조개) |

- 테마 코드(`asset_key`)는 프론트에 정의한 색 묶음의 이름과 같아야 합니다. 테마를 더할 때는 프론트 색 묶음과 시드를 함께 추가합니다.

## 재화 충전 (토스 결제)
```
1. 프론트 ──(packageId)──▶ POST /api/payments/orders
      서버: 패키지 가격으로 주문 생성 (orderId = 추측할 수 없는 값, 금액, 재화 수량, 상태 READY)
2. 프론트: 토스 결제위젯으로 결제창 열기 (orderId, 금액, successUrl, failUrl)
3. 결제 성공 ──▶ 토스가 프론트 /payments/success?paymentKey=...&orderId=...&amount=... 로 이동
4. 프론트 ──(paymentKey, orderId, amount)──▶ POST /api/payments/confirm
      서버: ├─ 주문이 내 것이고 READY인지 확인
            ├─ amount가 1번에서 저장한 금액과 같은지 확인 ──(다름)──▶ 400 PAYMENT_AMOUNT_MISMATCH
            ├─ 토스 승인 API 호출 (시크릿 키, Idempotency-Key = orderId)
            │     └─ 토스가 거절 (카드 한도 등) ──▶ 주문 FAILED → 502 PAYMENT_CONFIRM_FAILED (재화 안 넣음)
            └─ 성공 ──▶ 한 트랜잭션에서: 주문을 DONE으로 바꿈 (READY·FAILED일 때만 바뀌는 조건부 UPDATE)
                          ├─ 바뀜 ──▶ paymentKey·승인 시각 저장, 지갑 += 재화, 재화 내역(CHARGE) 기록
                          └─ 안 바뀜 (다른 요청이 먼저 처리함) ──▶ 재화를 넣지 않고 409 PAYMENT_ALREADY_PROCESSED
```

- **금액과 재화 수량은 서버가 정하고 서버가 확인합니다.** successUrl의 `amount`는 사용자가 주소를 고쳐 바꿀 수 있어서, 주문 생성 때 저장한 금액과 다르면 승인하지 않습니다. 재화 수량도 주문에 저장한 값으로 넣습니다.
- **승인 API는 서버에서만** 호출하고, 토스 시크릿 키는 환경변수로 관리합니다. 프론트에는 클라이언트 키만 둡니다.
- 성공 화면에서 새로고침해 confirm이 두 번 오면, 상태(이미 DONE)로 막고 `409 PAYMENT_ALREADY_PROCESSED`를 줍니다. 재화도 두 번 들어가지 않습니다. 토스 승인 API에도 `Idempotency-Key`를 붙여 중복 승인을 막습니다.
- **맨 앞의 READY 확인만으로는 부족합니다.** 토스 호출이 트랜잭션 밖이라, 두 요청이 거의 동시에 오면 둘 다 READY 확인을 통과하고 토스도 같은 키라 둘 다 성공을 돌려줍니다. 그래서 재화를 넣는 트랜잭션에서 `UPDATE payments SET status = 'DONE' ... WHERE id = ? AND status IN ('READY', 'FAILED')`로 바꾸고, **바뀐 행이 1개일 때만** 재화를 넣습니다.
  - FAILED도 바꾸는 것은 마지막 방어선입니다. 토스가 이 주문·금액으로 승인했다고 확인해 준 결제는 돈이 이미 나갔으므로, 그 사이 우리 쪽이 실패로 적었더라도 재화를 넣고 `log.error`로 남깁니다.
- 토스가 같은 멱등키의 첫 요청을 처리 중이라는 `409 IDEMPOTENT_REQUEST_PROCESSING`은 거절이 아니라 결과를 모르는 것으로 봅니다. 거절로 보면 주문이 FAILED가 되어 첫 요청이 승인을 받아도 재화를 넣지 못합니다 (성공 화면 새로고침, React StrictMode의 effect 두 번 실행).
- 충전 주문 만들기는 사용자별로 1분에 10회까지입니다 ([rate-limit.md](rate-limit.md)). 부를 때마다 주문이 하나씩 생기기 때문입니다.
- 승인 요청이 시간 초과로 끝나면 결과를 모르는 상태이므로, 토스 결제 조회 API로 실제 상태를 확인한 뒤 반영합니다.
- successUrl·failUrl은 프론트가 결제창을 열 때 `window.location.origin`으로 만듭니다. 서버가 만드는 주소가 아니므로 CloudFront 뒤의 주소 문제와 무관하고, 결제 API도 `/api/*` 아래라 CloudFront 설정을 더 할 것이 없습니다.
- 실제 결제(운영 키)로 바꾸려면 사업자 계약이 필요하므로 이 프로젝트 범위 밖입니다.
- **주문 생성 응답** (`201`): `{ "orderId": "haru_…", "orderName": "조개 100개", "amount": 1000, "currencyAmount": 100 }`. 프론트는 이 값 그대로 결제위젯을 엽니다. 주문 번호는 `haru_` + 무작위 32자입니다.
- **승인 요청과 응답**: 본문 `{ paymentKey, orderId, amount }`(성공 주소에 붙어 온 값 그대로) → `200 { "orderId": "haru_…", "currencyAmount": 100, "balance": 120 }`. `balance`는 충전 뒤 잔액입니다.
  - 남의 주문이거나 없는 주문은 `404 NOT_FOUND`, READY가 아닌 주문(이미 승인·실패)은 `409 PAYMENT_ALREADY_PROCESSED`입니다.
  - 조회로도 결과를 모르면 `502 PAYMENT_CONFIRM_FAILED`이고 주문은 READY로 남습니다. 같은 값으로 다시 승인을 요청하면 이어서 처리됩니다.
- **내 결제 내역** (`GET /api/payments/me`): `{ items: [{ orderId, packageName, amount, currencyAmount, status, approvedAt, canceledAt, createdAt }] }`, 최근 50개, 최신순. 결제창만 열고 끝낸 READY 주문은 빼고 보여 줍니다.

## 아이템 구매 (재화 사용)
```
프론트 ──▶ POST /api/shop/items/{itemId}/purchase
      서버 (한 트랜잭션):
        ├─ 판매 중인 아이템인지 ──(아님)──▶ 404 NOT_FOUND
        ├─ 내 지갑 행을 SELECT ... FOR UPDATE로 잠금
        ├─ 이미 가진 아이템인지 ──(예)──▶ 409 ITEM_ALREADY_OWNED
        ├─ 잔액 ≥ 가격인지 ──(부족)──▶ 409 INSUFFICIENT_BALANCE
        └─ 잔액 차감, 재화 내역(PURCHASE) 기록, user_items 추가 ──▶ 새 잔액 응답
```

- **가격은 서버의 `items` 값만 씁니다.** 요청에 가격을 받지 않습니다.
- 두 탭에서 동시에 사도 지갑 행 잠금 때문에 잔액이 음수가 되지 않습니다. 마지막 방어선으로 `wallets.balance >= 0` CHECK 제약과 `user_items (user_id, item_id)` unique 제약을 둡니다.
- **구매 응답**: `200 { "itemId": 3, "balance": 50 }`. `balance`는 산 뒤의 잔액입니다.
- **내 지갑 응답** (`GET /api/me/wallet`): 잔액과 최근 재화 내역 20개(최신순).
  ```json
  {
    "balance": 50,
    "recentEntries": [
      { "id": 7, "amount": -50, "reason": "PURCHASE", "itemId": 3, "createdAt": "2026-12-04T06:00:00Z" }
    ]
  }
  ```
  `amount`는 충전·지급이면 +, 구매·회수면 -입니다. `itemId`는 구매 내역에만 있고 나머지는 `null`입니다.
- **내 아이템 응답** (`GET /api/me/items`): `{ items: [{ itemId, name, type, assetKey, purchasedAt }] }`, 최근에 산 것부터. 한 번 사면 계속 가지므로 판매를 끝낸 아이템도 보여 줍니다. 판매 아이템 수보다 많아질 수 없어 쪽을 나누지 않습니다. `itemId`는 섬 테마 적용 요청의 `itemId`로 그대로 씁니다. 착용·배치 상태는 아바타·섬 꾸미기를 설계할 때 더합니다.
- 산 아이템은 환불하지 않습니다 (재화로 산 것이라 돈이 오간 것이 아님).
- **섬 테마 적용**: 섬장이 자기가 가진 테마를 `PUT /api/islands/{islandId}/theme`(본문 `itemId`, 기본 테마로 되돌릴 때는 `null`)으로 적용합니다. 서버는 섬장인지(아니면 `403 NOT_ISLAND_OWNER`), 그 테마를 가졌는지(아니면 `404 NOT_FOUND`) 확인하고 `islands.theme_item_id`를 바꾼 뒤 presence 채널로 `THEME` 이벤트를 보냅니다. 섬 입장 스냅샷에도 테마를 넣습니다. 테마는 프론트에 정의한 색 묶음의 이름(예: `sunset`)이라, 3D 담당은 그 이름에 맞는 하늘·바다·조명 값만 읽어 적용하면 됩니다.
- 아바타 꾸미기를 착용하면 다른 섬원에게 보여야 하므로, 착용 정보는 섬 입장 스냅샷과 `JOIN`에 함께 넣고 바꿀 때 presence 채널로 알립니다. 자세한 형식은 섬 꾸미기 설계 때 정합니다.

## 환불과 관리자 지급 ([⑧ 관리자](admin.md#admin))
- **환불은 재화 패키지만**, 그리고 **충전한 재화를 쓰지 않았을 때만** 됩니다. 이미 써서 잔액이 모자라면 `409 REFUND_NOT_ALLOWED`입니다. 탈퇴한 회원은 지갑이 지워져 회수할 재화가 없으므로 같은 코드로 거절합니다.
- **환불은 재화를 먼저 회수한 뒤 토스에 취소를 요청합니다.** 잔액 확인 → 토스 취소 → 회수 순서로 하면, 토스 응답을 기다리는 사이에 사용자가 재화를 써서 돈은 돌려받고 재화도 쓴 상태가 됩니다.
  ```
  1. 트랜잭션: 주문 행 → 지갑 행을 FOR UPDATE로 잠금 → 주문이 DONE이고 잔액 ≥ 패키지 수량인지 확인
               → 재화 회수(REFUND 내역), 주문 상태 REFUNDING, 조치 이력(REFUND) → 커밋
  2. 토스 결제 취소 API 호출 (트랜잭션 밖, Idempotency-Key `refund_{orderId}_{되돌린 횟수}`)
  3. 취소됨      ──▶ 트랜잭션: 주문 CANCELED, 취소 시각 저장
     토스가 거절 ──▶ 토스 결제 조회로 아직 DONE인지 확인한 뒤에만
                    트랜잭션: 재화를 되돌림(REFUND_ROLLBACK 내역), 주문 DONE → 502 PAYMENT_CONFIRM_FAILED
                    (토스 문구, 문구가 없으면 "결제를 취소하지 못했습니다")
                    (조회해 보니 CANCELED면 취소됨으로, 조회도 안 되면 결과를 모름으로 처리)
     결과를 모름 ──▶ REFUNDING으로 둠 (응답 200, status REFUNDING)
  ```
  - `REFUNDING`으로 남은 주문은 관리자 결제 화면에 "환불 확인 필요"로 보여 주고, 같은 주문에 환불을 다시 누르면 재화를 또 회수하지 않고 **2번(같은 멱등키로 다시 취소 요청)부터** 이어서 처리합니다. 토스는 같은 멱등키의 요청이 이미 처리됐으면 그 결과를 돌려주고, 전액 취소된 결제는 `ALREADY_CANCELED_PAYMENT`로 답하므로(취소됨으로 봄) 두 번 취소되지 않습니다. 조회만으로는 "아직 DONE"이 취소 요청이 닿지 않은 것인지 거절된 것인지 알 수 없어서, 다시 요청하는 쪽이 확실합니다.
  - 멱등키의 되돌린 횟수는 그 주문의 `REFUND_ROLLBACK` 내역 수입니다. 결과를 몰라 다시 누를 때는 횟수가 그대로라 **같은 키**이고, 토스가 거절해 되돌린 뒤 다시 환불할 때는 횟수가 늘어 **새 키**입니다. 토스 문서는 성공 응답만 15일 동안 같은 키에 저장해 돌려준다고 하고 실패 응답은 적혀 있지 않아서, 같은 키를 다시 쓰면 예전 거절만 돌려받을 수 있기 때문입니다. 되돌리기 전에 조회로 아직 DONE인 것을 확인하므로 새 키로 보내도 두 번 취소되지 않습니다.
  - 거절일 때 조회로 한 번 더 확인하는 이유: 결과를 몰랐던 앞 요청이 실제로는 취소됐는데 다시 보낸 요청이 다른 이유로 거절될 수 있습니다. 그때 재화를 되돌리면 돈과 재화를 모두 돌려주게 됩니다.
  - 토스에 보내는 취소 사유는 고정 문구("관리자 환불")입니다. 다시 요청할 때 같은 멱등키에 다른 본문을 보내지 않기 위해서이고, 관리자가 적은 사유(1~200자)는 조치 이력에만 남깁니다. 다시 누른 요청은 같은 환불이라 조치 이력을 새로 남기지 않습니다.
  - 그사이 회원이 탈퇴해 지갑이 없어졌으면, 토스가 거절했을 때 재화를 되돌리지 않고 주문만 `DONE`으로 돌립니다.
  - 주문 상태는 조건부 UPDATE로만 바꿉니다 (DONE → REFUNDING, REFUNDING → CANCELED·DONE). 두 관리자가 동시에 눌러도 재화는 한 번만 회수하고 한 번만 되돌립니다.
  - 되돌릴 때는 주문 행을 잠그고, 되돌린 횟수가 **취소를 보낼 때의 시도 번호 그대로일 때만** 되돌립니다. 앞 시도의 거절이 늦게 도착했는데 그사이 되돌림과 새 환불(다음 시도)이 시작됐다면, 새 시도의 회수를 되돌리지 않고 409 `CONFLICT`로 끝냅니다. 되돌려 버리면 새 시도의 취소가 성공했을 때 돈과 재화를 모두 돌려주게 됩니다.
  - 조치 이력의 `REFUND`는 **환불을 시도한 기록**이고, 결과는 주문 상태와 재화 내역(`REFUND_ROLLBACK`)으로 봅니다. 토스가 거절해 되돌려도 조치 이력은 고치거나 지우지 않습니다 (추가만 하는 기록).
- 관리자는 사유(1~200자)를 적고 재화를 지급(ADMIN_GRANT)하거나 회수(ADMIN_REVOKE)할 수 있습니다. 수량은 정수 1~1,000,000이고, 소수를 보내면 잘라서 지급하지 않고 400으로 거절합니다.
  - 한 트랜잭션에서 지갑 행을 `FOR UPDATE`로 잠그고 → 잔액을 바꾸고 → 조치 이력(`CURRENCY_GRANT`·`CURRENCY_REVOKE`, 대상은 회원) → 재화 내역을 남깁니다. 재화 내역의 `admin_action_id`에 그 조치 id를 넣어 둘을 잇습니다.
  - **회수해도 잔액은 0 밑으로 내려가지 않습니다.** 잔액보다 많이 회수하면 잔액만큼만 거두지 않고 `409 INSUFFICIENT_BALANCE`("잔액(N)보다 많이 회수할 수 없습니다")로 거절합니다. 관리자가 적은 수량과 실제로 거둔 수량이 달라지지 않게 하기 위해서입니다.
  - 지갑이 없으면(없는 회원, 탈퇴한 회원) `404 NOT_FOUND`입니다.
  - 관리자는 **자기 계정에는** 지급·회수할 수 없습니다 (`403 ADMIN_TARGET_FORBIDDEN`, [관리자 보호](admin.md#admin)).
  - DB도 `ADMIN_GRANT`·`ADMIN_REVOKE` 내역에 조치 id가 있어야 하고(CHECK), 그 id는 `admin_actions`에 있어야 합니다(외래 키).
- 관리자 결제 목록과 회원 재화 보기는 [관리자 API 표](admin.md#admin)에 있습니다. 결과를 몰라 `REFUNDING`으로 남은 결제는 `status=REFUNDING`으로 모아 보고, 환불을 다시 눌러 마무리합니다.

## 데이터
| 테이블 | 내용 | 제약 |
|---|---|---|
| `currency_packages` | 재화 패키지 (이름, 재화 수량, 가격, 판매 여부) | |
| `payments` | 주문·결제 (`order_id`, `user_id`, `package_id`, 금액, 재화 수량, 상태 `READY`/`DONE`/`FAILED`/`REFUNDING`/`CANCELED`, `payment_key`, 승인·취소 시각) | `order_id` unique |
| `wallets` | 지갑 (`user_id`, 잔액) | `user_id` PK, `balance >= 0` |
| `currency_ledger` | 재화 내역 (`user_id`, 변화량 ±, 사유 `CHARGE`/`PURCHASE`/`REFUND`/`REFUND_ROLLBACK`/`ADMIN_GRANT`/`ADMIN_REVOKE`, 관련 주문·아이템·조치 id, 시각) | 추가만 하고 고치지 않음 |
| `items` | 아이템 (이름, 종류 `THEME`/`AVATAR`/`ISLAND`, 가격(재화), 모델·이미지 경로 또는 테마 이름, 판매 여부) | |
| `user_items` | 보유 아이템 (`user_id`, `item_id`, 산 시각, 착용·배치 상태) | `(user_id, item_id)` unique |

- 지갑 잔액은 `currency_ledger`의 합과 항상 같아야 합니다. 잔액을 바꾸는 코드는 **내역 기록과 같은 트랜잭션**에서만 실행합니다.
- 잔액을 바꾸는 코드(구매·충전·환불·관리자 지급)는 모두 지갑 행을 `FOR UPDATE`로 잠그고 읽습니다. 잠금이 없으면 두 요청이 같은 잔액을 읽고 둘 다 성공하며, `balance >= 0` CHECK로는 이를 막지 못합니다.
- 회원이 탈퇴하면 `ShopFacade.deleteUserData`가 탈퇴 트랜잭션 안에서 `user_items`와 `wallets`를 지웁니다. `currency_ledger`는 추가만 하는 기록이라 남깁니다.
- 섬 테마를 적용할 때 섬 기능은 `ShopFacade.ownsTheme(userId, themeItemId)`로 섬장이 가진 테마인지 확인합니다. 기본 테마(`null`)와 산 섬 테마(판매를 끝낸 것 포함)는 true, 없는 아이템·테마가 아닌 아이템·사지 않은 테마는 예외 없이 false입니다.
- 지갑은 회원 가입 때(섬 생성과 같은 트랜잭션) 잔액 0으로 만듭니다. 가입 코드가 발행하는 `UserSignedUpEvent`를 상점 기능의 리스너가 받아 만듭니다 ([받는 법](users.md#signup-event)). 그래서 결제 담당은 **`wallets` 테이블과 이 리스너를 먼저** 올립니다. 나머지 결제·상점 기능은 병행으로 진행합니다.

## API
| 메서드 | 경로 | 하는 일 |
|---|---|---|
| GET | `/api/shop/packages` | 재화 패키지 목록 |
| POST | `/api/payments/orders` | 충전 주문 생성 (`packageId`) |
| POST | `/api/payments/confirm` | 결제 승인 + 재화 지급 |
| GET | `/api/payments/me` | 내 결제 내역 |
| GET | `/api/me/wallet` | 내 잔액과 최근 재화 내역 |
| GET | `/api/shop/items` | 아이템 목록 (내가 가진 것 표시) |
| POST | `/api/shop/items/{itemId}/purchase` | 아이템 구매 |
| GET | `/api/me/items` | 내 아이템 (최근에 산 것부터) |
