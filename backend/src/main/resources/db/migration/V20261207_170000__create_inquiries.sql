-- 문의 (specs/admin.md "문의"). 사용자가 쓰고 관리자가 답한다. 사용자는 고치거나 지울 수 없다.
CREATE TABLE inquiries (
    id          BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT        NOT NULL,
    category    VARCHAR(20)   NOT NULL,
    title       VARCHAR(100)  NOT NULL,
    content     VARCHAR(2000) NOT NULL,
    status      VARCHAR(20)   NOT NULL,
    answer      VARCHAR(2000),
    answered_by BIGINT,
    answered_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ   NOT NULL,
    updated_at  TIMESTAMPTZ   NOT NULL,

    -- 탈퇴해도 회원 행은 익명화로 남으므로 문의도 그대로 둔다.
    CONSTRAINT fk_inquiries_user_id FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_inquiries_answered_by FOREIGN KEY (answered_by) REFERENCES users (id),

    CONSTRAINT ck_inquiries_category CHECK (category IN ('ACCOUNT', 'PAYMENT', 'BUG', 'SUGGESTION', 'ETC')),
    CONSTRAINT ck_inquiries_status CHECK (status IN ('OPEN', 'ANSWERED', 'CLOSED')),

    -- 앞뒤 공백을 뺀 값만 저장하고, 공백만 있는 글은 받지 않는다.
    CONSTRAINT ck_inquiries_title CHECK (title = btrim(title) AND char_length(title) >= 1),
    CONSTRAINT ck_inquiries_content CHECK (content = btrim(content) AND char_length(content) >= 1),
    CONSTRAINT ck_inquiries_answer CHECK (answer = btrim(answer) AND char_length(answer) >= 1),

    -- 답변, 답변한 관리자, 답변 시각은 함께 있거나 함께 없다.
    CONSTRAINT ck_inquiries_answer_fields CHECK (
        (answer IS NULL) = (answered_by IS NULL) AND (answer IS NULL) = (answered_at IS NULL)),
    -- OPEN은 답변 전, ANSWERED는 답변이 있음. CLOSED는 답변 없이 닫을 수도 있다 (스팸 등).
    CONSTRAINT ck_inquiries_status_answer CHECK (
        (status <> 'OPEN' OR answer IS NULL) AND (status <> 'ANSWERED' OR answer IS NOT NULL))
);

-- 내 문의 목록(최근 것부터)과 답변을 기다리는 내 문의 수.
CREATE INDEX idx_inquiries_user_id_id ON inquiries (user_id, id DESC);
-- 관리자 문의 목록(상태로 거름)과 대시보드의 미처리 문의 수.
CREATE INDEX idx_inquiries_status_id ON inquiries (status, id DESC);
