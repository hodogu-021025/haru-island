-- 상점 진열대: 재화 충전 패키지, 재화로 사는 아이템, 회원이 가진 아이템 (specs/shop.md).
-- 판매하는 상품 데이터는 다음 마이그레이션 파일에 따로 넣는다.

-- 재화 충전 패키지. 토스 테스트 결제로 사면 currency_amount만큼 지갑에 들어온다.
CREATE TABLE currency_packages (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name            VARCHAR(50) NOT NULL,
    -- 지갑에 들어오는 재화 수량
    currency_amount BIGINT      NOT NULL,
    -- 결제 금액 (원)
    price           BIGINT      NOT NULL,
    on_sale         BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_currency_packages_currency_amount CHECK (currency_amount > 0),
    CONSTRAINT ck_currency_packages_price CHECK (price > 0)
);

-- 재화로 사는 아이템. 한 번 사면 계속 갖는 단건 아이템만 둔다.
CREATE TABLE items (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(50)  NOT NULL,
    type       VARCHAR(20)  NOT NULL,
    -- 가격 (재화)
    price      BIGINT       NOT NULL,
    -- 테마는 프론트에 정의한 색 묶음 이름(예: sunset), 아바타·섬 꾸미기는 모델·이미지 경로
    asset_key  VARCHAR(100) NOT NULL,
    on_sale    BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_items_type CHECK (type IN ('THEME', 'AVATAR', 'ISLAND')),
    CONSTRAINT ck_items_price CHECK (price > 0),
    -- 같은 종류 안에서 같은 테마 이름·모델을 두 번 팔지 않는다.
    CONSTRAINT uk_items_type_asset_key UNIQUE (type, asset_key)
);

-- 회원이 가진 아이템. 산 시각은 created_at. 착용·배치 상태는 아바타·섬 꾸미기를 설계할 때 컬럼을 추가한다.
CREATE TABLE user_items (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL,
    item_id    BIGINT      NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_user_items_user_id FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_user_items_item_id FOREIGN KEY (item_id) REFERENCES items (id),
    -- 같은 아이템을 두 번 갖지 않는다 (동시에 두 번 사도 DB가 막는 마지막 방어선). 회원별 보유 조회에도 이 인덱스를 쓴다.
    CONSTRAINT uk_user_items_user_id_item_id UNIQUE (user_id, item_id)
);
