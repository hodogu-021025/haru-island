-- 금칙어 (specs/admin.md "금칙어"). 관리자가 등록·삭제하고 서버는 메모리에 캐시해 둔다.
-- 보낸 메시지를 막지 않고 금칙어 부분만 ***로 가려서 전달한다.
-- 원문은 chat_messages에 그대로 남는다. 신고를 처리하는 관리자가 무슨 말이었는지 봐야 하기 때문이다.
-- 등록한 관리자를 반드시 남기므로 created_by에 NOT NULL을 건다. 관리자는 탈퇴해도 users 행이 남아 ON DELETE를 걸지 않는다.

CREATE TABLE banned_words (
    id         BIGINT      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    word       VARCHAR(50) NOT NULL,
    created_by BIGINT      NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_banned_words_created_by FOREIGN KEY (created_by) REFERENCES users (id),

    -- 같은 말을 두 번 등록하지 못하게 한다 (specs/admin.md 표 "단어 unique").
    CONSTRAINT uq_banned_words_word UNIQUE (word),

    -- 앞뒤 공백을 뺀 값만, 소문자로만 저장한다.
    -- 서버가 메시지를 소문자로 바꿔 놓고 찾기 때문이다. 그래야 "Fuck"처럼 대소문자를 섞어 써도 걸린다.
    -- 저장할 때부터 소문자로 맞춰 두지 않으면 "Fuck"과 "fuck"이 둘 다 등록되어 unique가 뚫린다.
    CONSTRAINT ck_banned_words_word CHECK (
        word = btrim(word) AND char_length(word) >= 1 AND word = lower(word)
    )
);
