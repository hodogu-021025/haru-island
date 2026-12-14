-- 재화 충전 주문·결제 (specs/shop.md "재화 충전"). 토스 테스트 결제로 재화 패키지를 산다.
-- 금액과 재화 수량은 주문을 만들 때 패키지에서 복사해 둔다. 승인 때는 이 값만 믿는다 (나중에 패키지 값이 바뀌어도 주문은 그대로).

CREATE TABLE payments (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- 토스에 넘기는 주문 번호. 추측할 수 없는 무작위 값 (토스 규칙: 영문·숫자·-·_ 6~64자)
    order_id        VARCHAR(64)  NOT NULL,
    user_id         BIGINT       NOT NULL,
    package_id      BIGINT       NOT NULL,
    -- 결제 금액 (원)
    amount          BIGINT       NOT NULL,
    -- 지갑에 넣을 재화 수량
    currency_amount BIGINT       NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    -- 토스가 승인 때 준 결제 키. 환불(취소)할 때 쓴다.
    payment_key     VARCHAR(200),
    approved_at     TIMESTAMPTZ,
    canceled_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_payments_order_id UNIQUE (order_id),
    CONSTRAINT uk_payments_payment_key UNIQUE (payment_key),
    CONSTRAINT fk_payments_user_id FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_payments_package_id FOREIGN KEY (package_id) REFERENCES currency_packages (id),
    CONSTRAINT ck_payments_amount CHECK (amount > 0),
    CONSTRAINT ck_payments_currency_amount CHECK (currency_amount > 0),
    CONSTRAINT ck_payments_status CHECK (status IN ('READY', 'DONE', 'FAILED', 'REFUNDING', 'CANCELED')),
    -- 승인된 결제(DONE 이후)에는 결제 키와 승인 시각이 있어야 한다.
    CONSTRAINT ck_payments_approved CHECK (
        status IN ('READY', 'FAILED') OR (payment_key IS NOT NULL AND approved_at IS NOT NULL)
    )
);

-- 내 결제 내역 (회원별 최신순)
CREATE INDEX idx_payments_user_id ON payments (user_id, id);
