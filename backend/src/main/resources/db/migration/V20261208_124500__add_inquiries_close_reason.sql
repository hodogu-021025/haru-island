-- 문의 종료 사유 (specs/admin.md "문의"). 관리자가 닫을 때 남기는 한 줄 메모이고 회원에게는 보여 주지 않는다.
-- 비워 두고 닫아도 되고, 닫힌(CLOSED) 문의에만 있다. 다시 열거나 답하면 지운다.

ALTER TABLE inquiries
    ADD COLUMN close_reason VARCHAR(200);

ALTER TABLE inquiries
    ADD CONSTRAINT ck_inquiries_close_reason CHECK (
        close_reason IS NULL
        OR (status = 'CLOSED' AND close_reason = btrim(close_reason) AND char_length(close_reason) >= 1)
    );
