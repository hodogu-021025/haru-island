-- 초대 링크. 섬장이 만들어 메신저 등으로 직접 전하고, 링크를 연 사람이 로그인해서 수락한다 (specs/island.md).
-- 토큰 원문은 저장하지 않고 SHA-256 해시(16진수 64자)만 저장한다. DB가 새어도 링크를 다시 만들 수 없게 하기 위해서다.

CREATE TABLE island_invite_links (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    island_id  BIGINT      NOT NULL,
    creator_id BIGINT      NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked    BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    -- 섬이 지워지면(섬장 탈퇴) 링크도 함께 지운다.
    CONSTRAINT fk_island_invite_links_island_id FOREIGN KEY (island_id) REFERENCES islands (id) ON DELETE CASCADE,
    CONSTRAINT fk_island_invite_links_creator_id FOREIGN KEY (creator_id) REFERENCES users (id),
    CONSTRAINT uk_island_invite_links_token_hash UNIQUE (token_hash)
);

-- 섬마다 폐기되지 않은 링크는 1개. 새로 만들 때 이전 링크를 폐기한다.
CREATE UNIQUE INDEX uk_island_invite_links_island_id_active ON island_invite_links (island_id) WHERE revoked = FALSE;
