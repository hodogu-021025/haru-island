-- 섬의 공유 일정 (specs/calendar.md).
-- 시간 일정은 start_at·end_at(timestamptz), 종일 일정은 start_date·end_date(date)만 채운다. 끝은 포함하지 않는다.
CREATE TABLE schedules (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    island_id  BIGINT      NOT NULL,
    author_id  BIGINT      NOT NULL,
    title      VARCHAR(100) NOT NULL,
    all_day    BOOLEAN     NOT NULL,
    start_at   TIMESTAMPTZ,
    end_at     TIMESTAMPTZ,
    start_date DATE,
    end_date   DATE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    -- 섬이 지워지면(섬장 탈퇴) 그 섬의 일정도 함께 지운다.
    CONSTRAINT fk_schedules_island_id FOREIGN KEY (island_id) REFERENCES islands (id) ON DELETE CASCADE,

    -- 회원은 지우지 않고 익명화하므로, 작성자가 탈퇴해도 일정은 남는다 ("탈퇴한 사용자"로 표시).
    CONSTRAINT fk_schedules_author_id FOREIGN KEY (author_id) REFERENCES users (id),

    -- 제목은 앞뒤 공백을 뺀 값만 저장하고 비어 있으면 안 된다.
    CONSTRAINT ck_schedules_title CHECK (title = btrim(title) AND char_length(title) >= 1),

    -- 종일 여부에 따라 한쪽 쌍만 채운다.
    CONSTRAINT ck_schedules_all_day CHECK (
        (all_day AND start_date IS NOT NULL AND end_date IS NOT NULL AND start_at IS NULL AND end_at IS NULL)
        OR (NOT all_day AND start_at IS NOT NULL AND end_at IS NOT NULL AND start_date IS NULL AND end_date IS NULL)
    ),

    -- 끝은 포함하지 않으므로 시작보다 늦어야 한다 (12월 3일 하루 종일은 3일~4일).
    CONSTRAINT ck_schedules_time_range CHECK (end_at > start_at),
    CONSTRAINT ck_schedules_date_range CHECK (end_date > start_date)
);

-- 캘린더 한 화면 범위 조회(섬 + 기간)용. 시간 일정과 종일 일정을 따로 찾는다.
CREATE INDEX idx_schedules_island_id_start_at ON schedules (island_id, start_at) WHERE NOT all_day;
CREATE INDEX idx_schedules_island_id_start_date ON schedules (island_id, start_date) WHERE all_day;
