-- 회원과 연결된 소셜 계정 (지금은 구글만). 구글 사용자는 이메일이 아니라 구글의 고유 ID(sub)로 찾는다 (specs/auth.md "구글 로그인").
-- 같은 이메일의 자체 가입 회원이 있어도 자동으로 합치지 않는다. 그래서 email은 화면 표시용이고 로그인·계정 찾기에 쓰지 않는다.
CREATE TABLE social_accounts (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id          BIGINT       NOT NULL,
    provider         VARCHAR(20)  NOT NULL,
    provider_user_id VARCHAR(255) NOT NULL,
    email            VARCHAR(255),
    created_at       TIMESTAMPTZ  NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_social_accounts_user_id FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_social_accounts_provider CHECK (provider IN ('GOOGLE'))
);

-- 구글 계정 하나는 회원 한 명에만 연결된다. 구글 가입이 동시에 두 번 들어오면 이 제약이 마지막에 막는다.
CREATE UNIQUE INDEX uk_social_accounts_provider_provider_user_id ON social_accounts (provider, provider_user_id);

-- 회원 한 명에게 같은 제공자의 계정은 하나만 연결된다. 내 정보의 구글 연결 여부 조회에도 쓴다.
CREATE UNIQUE INDEX uk_social_accounts_user_id_provider ON social_accounts (user_id, provider);
