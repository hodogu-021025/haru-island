-- 닉네임 초대. 섬장(또는 혼자인 사람)이 닉네임으로 보내고, 받는 사람이 수락·거절한다 (specs/island.md).
-- 만료는 expires_at으로 판단한다. 만료된 대기 중 초대는 같은 사람을 다시 초대할 때 EXPIRED로 바꾼다.

CREATE TABLE island_invites (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    island_id  BIGINT      NOT NULL,
    inviter_id BIGINT      NOT NULL,
    invitee_id BIGINT      NOT NULL,
    status     VARCHAR(20) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    -- 섬이 지워지면(섬장 탈퇴) 초대도 함께 지운다.
    CONSTRAINT fk_island_invites_island_id FOREIGN KEY (island_id) REFERENCES islands (id) ON DELETE CASCADE,
    CONSTRAINT fk_island_invites_inviter_id FOREIGN KEY (inviter_id) REFERENCES users (id),
    CONSTRAINT fk_island_invites_invitee_id FOREIGN KEY (invitee_id) REFERENCES users (id),
    CONSTRAINT ck_island_invites_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELED', 'EXPIRED')),
    CONSTRAINT ck_island_invites_not_self CHECK (inviter_id <> invitee_id)
);

-- 같은 섬이 같은 사람에게 보낸 대기 중 초대는 1개. 섬별 대기 중 초대 목록에도 쓴다.
CREATE UNIQUE INDEX uk_island_invites_island_id_invitee_id_pending
    ON island_invites (island_id, invitee_id) WHERE status = 'PENDING';

-- 내가 받은 대기 중 초대 목록
CREATE INDEX idx_island_invites_invitee_id_pending ON island_invites (invitee_id) WHERE status = 'PENDING';

-- 수락하면 받는 사람이 보낸 대기 중 초대를 모두 취소한다
CREATE INDEX idx_island_invites_inviter_id_pending ON island_invites (inviter_id) WHERE status = 'PENDING';
