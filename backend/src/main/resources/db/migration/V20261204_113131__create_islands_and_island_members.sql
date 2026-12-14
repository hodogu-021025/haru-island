-- 섬과 섬 소속. 내 섬은 회원가입 때 만든다 (가입 이벤트를 받는 IslandOnSignup).
-- theme_item_id는 상점의 아이템 테이블이 생긴 뒤 외래 키를 붙인다. NULL이면 기본 테마.

CREATE TABLE islands (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner_id      BIGINT      NOT NULL,
    name          VARCHAR(30) NOT NULL,
    theme_item_id BIGINT,
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_islands_owner_id FOREIGN KEY (owner_id) REFERENCES users (id),
    -- 한 사람당 내 섬 1개
    CONSTRAINT uk_islands_owner_id UNIQUE (owner_id)
);

CREATE TABLE island_members (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    island_id  BIGINT      NOT NULL,
    user_id    BIGINT      NOT NULL,
    role       VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_island_members_island_id FOREIGN KEY (island_id) REFERENCES islands (id) ON DELETE CASCADE,
    CONSTRAINT fk_island_members_user_id FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_island_members_role CHECK (role IN ('OWNER', 'MEMBER')),
    -- 같은 섬에 두 번 들어가지 않는다. 섬별 멤버 조회에도 이 인덱스를 쓴다.
    CONSTRAINT uk_island_members_island_id_user_id UNIQUE (island_id, user_id),
    -- 내 섬(OWNER) 1개 + 초대받은 섬(MEMBER) 1개까지를 DB가 보장한다. 사람별 소속 조회에도 이 인덱스를 쓴다.
    CONSTRAINT uk_island_members_user_id_role UNIQUE (user_id, role)
);
