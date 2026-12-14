-- 신고와 경고 (specs/admin.md "신고", "경고").
-- 신고는 사용자가 넣고 관리자가 처리한다. 처리에서 "경고"를 고르면 warnings에 쌓이고,
-- 3회가 되면 자동으로 7일 정지한다 (횟수·기간은 설정값).

CREATE TABLE reports (
    id             BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reporter_id    BIGINT       NOT NULL,
    target_type    VARCHAR(20)  NOT NULL,
    target_id      BIGINT       NOT NULL,
    reason         VARCHAR(20)  NOT NULL,
    description    VARCHAR(500),
    copied_content VARCHAR(200),
    status         VARCHAR(20)  NOT NULL,
    resolved_by    BIGINT,
    resolved_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL,

    -- 탈퇴해도 회원 행은 익명화로 남으므로 신고도 그대로 둔다.
    CONSTRAINT fk_reports_reporter_id FOREIGN KEY (reporter_id) REFERENCES users (id),
    CONSTRAINT fk_reports_resolved_by FOREIGN KEY (resolved_by) REFERENCES users (id),

    -- target_id에는 FK를 걸지 않는다. 섬이 지워지면 그 섬의 채팅 기록도 함께 지워지는데,
    -- 신고에는 원문을 복사해 두어 처리에 문제가 없기 때문이다 (specs/chat.md "전체 채팅 저장과 기록 조회").

    -- 같은 사람이 같은 대상을 다시 신고하지 못하게 한다 (specs/admin.md "중복 신고 방지", 409 ALREADY_REPORTED).
    CONSTRAINT uq_reports_reporter_target UNIQUE (reporter_id, target_type, target_id),

    CONSTRAINT ck_reports_target_type CHECK (target_type IN ('USER', 'CHAT_MESSAGE')),
    CONSTRAINT ck_reports_reason CHECK (reason IN ('ABUSE', 'SPAM', 'SEXUAL', 'IMPERSONATION', 'ETC')),
    CONSTRAINT ck_reports_status CHECK (status IN ('OPEN', 'DISMISSED', 'WARNED', 'SUSPENDED')),

    -- 앞뒤 공백을 뺀 값만 저장하고, 공백만 있는 글은 받지 않는다. 설명은 없어도 된다(사유만 고를 수 있음).
    CONSTRAINT ck_reports_description CHECK (description = btrim(description) AND char_length(description) >= 1),

    -- 메시지 신고는 원문을 복사해 두고, 사용자 신고는 복사할 원문이 없다.
    -- 복사본은 원문 그대로여야 처리 근거가 되므로 btrim으로 다듬지 않는다 (chat_messages가 이미 다듬어 저장한다).
    CONSTRAINT ck_reports_copied_content CHECK (
        (target_type = 'CHAT_MESSAGE') = (copied_content IS NOT NULL)),

    -- 처리한 관리자와 처리 시각은 함께 있거나 함께 없고, OPEN일 때만 비어 있다.
    CONSTRAINT ck_reports_resolved_fields CHECK (
        (resolved_by IS NULL) = (resolved_at IS NULL)
        AND (status = 'OPEN') = (resolved_at IS NULL))
);

-- 관리자 신고 목록(상태로 거름, 미처리 먼저)과 대시보드의 미처리 신고 수.
CREATE INDEX idx_reports_status_id ON reports (status, id DESC);

CREATE TABLE warnings (
    id           BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    report_id    BIGINT       NOT NULL,
    reason       VARCHAR(500) NOT NULL,
    confirmed_at TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL,

    CONSTRAINT fk_warnings_user_id FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_warnings_report_id FOREIGN KEY (report_id) REFERENCES reports (id),

    -- 한 신고로 경고를 두 번 주지 못하게 한다. 경고는 신고 처리에서만 나온다 (specs/admin.md "경고").
    CONSTRAINT uq_warnings_report_id UNIQUE (report_id),

    CONSTRAINT ck_warnings_reason CHECK (reason = btrim(reason) AND char_length(reason) >= 1)
);

-- 확인 안 한 경고(배너용), 경고 3회 세기, 회원 상세의 경고 수.
CREATE INDEX idx_warnings_user_id_id ON warnings (user_id, id DESC);
