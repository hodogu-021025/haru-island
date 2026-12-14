-- 공지 (specs/admin.md "공지사항"). 관리자가 쓰고 모든 회원이 본다. 내용은 일반 텍스트로만 보여 준다.
-- 지우면 행을 남기고 지운 표시만 한다: 털린 관리자 계정으로 올렸다 지운 공지도 무엇이었는지 남게 하기 위해서다.
CREATE TABLE notices (
    id          BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title       VARCHAR(100)  NOT NULL,
    content     VARCHAR(5000) NOT NULL,
    pinned      BOOLEAN       NOT NULL,
    created_by  BIGINT        NOT NULL,
    deleted_at  TIMESTAMPTZ,
    deleted_by  BIGINT,
    created_at  TIMESTAMPTZ   NOT NULL,
    updated_at  TIMESTAMPTZ   NOT NULL,

    CONSTRAINT fk_notices_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_notices_deleted_by FOREIGN KEY (deleted_by) REFERENCES users (id),

    -- 앞뒤 공백을 뺀 값만 저장하고, 공백만 있는 글은 받지 않는다.
    CONSTRAINT ck_notices_title CHECK (title = btrim(title) AND char_length(title) >= 1),
    CONSTRAINT ck_notices_content CHECK (content = btrim(content) AND char_length(content) >= 1),

    -- 지운 시각과 지운 관리자는 함께 있거나 함께 없다. 지운 공지는 고정되어 있지 않다 (고정 개수를 셀 때 지운 공지를 빼지 않아도 되게).
    CONSTRAINT ck_notices_deleted CHECK ((deleted_at IS NULL) = (deleted_by IS NULL)),
    CONSTRAINT ck_notices_deleted_not_pinned CHECK (deleted_at IS NULL OR NOT pinned)
);

-- 사용자 목록: 고정 공지 전부, 그리고 나머지를 최근 것부터 id로 쪽을 넘긴다.
CREATE INDEX idx_notices_visible ON notices (pinned, id DESC) WHERE deleted_at IS NULL;
