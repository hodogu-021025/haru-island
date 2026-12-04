-- 재화 내역. 지갑 잔액이 바뀔 때마다 한 줄씩 추가하고, 고치거나 지우지 않는다 (specs/shop.md).
-- 지갑 잔액은 이 표의 amount 합과 항상 같아야 해서, 잔액을 바꾸는 코드는 내역 기록과 같은 트랜잭션에서만 실행한다.

CREATE TABLE currency_ledger (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         BIGINT      NOT NULL,
    -- 변화량. 충전·지급은 +, 구매·회수는 -
    amount          BIGINT      NOT NULL,
    reason          VARCHAR(20) NOT NULL,
    -- 관련 주문 (CHARGE, REFUND, REFUND_ROLLBACK). payments 테이블이 생기면 외래 키를 붙인다.
    payment_id      BIGINT,
    -- 관련 아이템 (PURCHASE)
    item_id         BIGINT,
    -- 관련 관리자 조치 (ADMIN_GRANT, ADMIN_REVOKE). admin_actions 테이블이 생기면 외래 키를 붙인다.
    admin_action_id BIGINT,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_currency_ledger_user_id FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_currency_ledger_item_id FOREIGN KEY (item_id) REFERENCES items (id),
    CONSTRAINT ck_currency_ledger_amount CHECK (amount <> 0),
    CONSTRAINT ck_currency_ledger_reason CHECK (
        reason IN ('CHARGE', 'PURCHASE', 'REFUND', 'REFUND_ROLLBACK', 'ADMIN_GRANT', 'ADMIN_REVOKE')
    )
);

-- 내 지갑 화면의 최근 내역 (회원별 최신순)
CREATE INDEX idx_currency_ledger_user_id ON currency_ledger (user_id, id);
