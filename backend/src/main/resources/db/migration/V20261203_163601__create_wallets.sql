-- 지갑. 회원 한 명당 하나이고, 회원가입 때 잔액 0으로 만든다 (가입 이벤트를 받는 WalletOnSignup).

CREATE TABLE wallets (
    -- 회원 한 명당 지갑 1개를 기본 키로 보장한다.
    user_id    BIGINT      PRIMARY KEY,
    balance    BIGINT      NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_wallets_user_id FOREIGN KEY (user_id) REFERENCES users (id),
    -- 코드에 버그가 있어도 잔액이 음수가 되지 않게 DB가 마지막으로 막는다.
    CONSTRAINT ck_wallets_balance CHECK (balance >= 0)
);
