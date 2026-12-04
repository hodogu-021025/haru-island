-- AI 섬지기 호출 기록 (specs/ai.md#ai-usage). 관리자 화면의 AI 사용량과 실패 로그가 이 테이블을 읽는다.
-- 사용자가 말한 내용(입력 텍스트)과 LLM 응답 원문은 저장하지 않는다. 30일이 지난 행은 지운다.

CREATE TABLE ai_calls (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         BIGINT       NOT NULL,
    -- 섬은 섬장이 탈퇴하면 함께 지워지므로 외래 키를 걸지 않는다. 기록은 남겨 두고 30일 뒤 지운다.
    island_id       BIGINT       NOT NULL,
    kind            VARCHAR(10)  NOT NULL,
    result          VARCHAR(20)  NOT NULL,
    -- 실패 원인: 제공자 HTTP 상태, 예외 종류, 짧은 메시지. 성공이면 모두 NULL.
    failure_status  INTEGER,
    failure_type    VARCHAR(100),
    failure_message VARCHAR(200),
    duration_ms     INTEGER      NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_ai_calls_user_id FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_ai_calls_kind CHECK (kind IN ('DRAFT', 'QUERY')),
    CONSTRAINT ck_ai_calls_result CHECK (result IN
        ('SUCCESS', 'PARSE_FAILED', 'RATE_LIMITED', 'QUOTA_EXCEEDED', 'PROVIDER_ERROR', 'TIMEOUT')),
    CONSTRAINT ck_ai_calls_duration_ms CHECK (duration_ms >= 0)
);

-- 관리자 화면의 "오늘·최근 7일" 집계와 30일 지난 행 삭제가 시각으로 찾는다.
CREATE INDEX idx_ai_calls_created_at ON ai_calls (created_at);
