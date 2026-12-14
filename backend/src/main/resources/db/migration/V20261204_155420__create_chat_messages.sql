-- 전체 채팅 기록. 서버가 DB에 먼저 저장한 뒤 id를 붙여 /topic 으로 발행하므로,
-- 신고와 관리자의 메시지 가리기가 이 id로 메시지를 가리킬 수 있다.
-- 섬이 지워지면 그 섬의 기록도 함께 지운다. 신고에는 원문을 복사해 두므로 처리에 문제가 없다.
-- 보낸 사람은 탈퇴해도 users 행이 남으므로(익명화), sender_id에는 ON DELETE를 걸지 않는다.

CREATE TABLE chat_messages (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    island_id BIGINT       NOT NULL,
    sender_id BIGINT       NOT NULL,
    content   VARCHAR(200) NOT NULL,
    blinded   BOOLEAN      NOT NULL DEFAULT FALSE,
    sent_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_chat_messages_island_id FOREIGN KEY (island_id) REFERENCES islands (id) ON DELETE CASCADE,
    CONSTRAINT fk_chat_messages_sender_id FOREIGN KEY (sender_id) REFERENCES users (id)
);

-- 섬에 들어올 때 최근 기록을, 위로 스크롤하면 before=id 로 그 앞을 50개씩 읽는다.
-- 섬으로 걸러낸 뒤 id 역순으로 바로 끊어 읽을 수 있도록 (island_id, id) 순서로 만든다.
CREATE INDEX idx_chat_messages_island_id_id ON chat_messages (island_id, id);
