-- 하루 기록 (specs/record.md). 날짜마다 기분 1개와 한 줄(없어도 됨). 나만 보는 기록이라 섬이 아니라 회원에 속한다.
CREATE TABLE daily_records (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    record_date DATE         NOT NULL,
    mood        VARCHAR(20)  NOT NULL,
    content     VARCHAR(100),
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,

    -- 탈퇴하면 회원 행은 익명화로 남으므로 지우기는 탈퇴 처리에서 따로 한다 (CONVENTIONS.md "탈퇴 때 지우기").
    CONSTRAINT fk_daily_records_user_id FOREIGN KEY (user_id) REFERENCES users (id),

    -- 하루에 1개. 다시 쓰면 덮어쓴다. 기간 조회(회원 + 날짜)도 이 인덱스를 쓴다.
    CONSTRAINT uk_daily_records_user_id_record_date UNIQUE (user_id, record_date),

    CONSTRAINT ck_daily_records_mood CHECK (mood IN ('GREAT', 'GOOD', 'OKAY', 'TIRED', 'SAD', 'ANGRY')),

    -- 한 줄은 앞뒤 공백을 뺀 값만 저장하고, 비었으면 NULL로 둔다.
    CONSTRAINT ck_daily_records_content CHECK (content = btrim(content) AND char_length(content) >= 1)
);
