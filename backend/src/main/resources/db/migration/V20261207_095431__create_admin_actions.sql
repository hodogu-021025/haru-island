-- 관리자 조치 이력 (specs/admin.md "조치 이력"). 남기기만 하고 수정·삭제하지 않는다 (API도 없음).
-- 다른 기능(신고, 공지, 문의, 환불, 재화, 채팅 관리)은 AdminFacade.recordAction으로 같은 트랜잭션 안에서 남긴다.

CREATE TABLE admin_actions (
    id          BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    admin_id    BIGINT       NOT NULL,
    action_type VARCHAR(40)  NOT NULL,
    target_type VARCHAR(20)  NOT NULL,
    -- 금칙어 변경처럼 대상 행이 지워질 수 있어 외래 키를 걸지 않는다.
    target_id   BIGINT,
    reason      VARCHAR(500),
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_admin_actions_admin_id FOREIGN KEY (admin_id) REFERENCES users (id),
    -- 명세의 조치 목록을 미리 모두 넣어 둔다. 담당자가 기능을 만들 때 제약을 바꾸지 않아도 된다.
    CONSTRAINT ck_admin_actions_action_type CHECK (action_type IN (
        'SUSPEND', 'UNSUSPEND', 'WARN', 'REPORT_DISMISS', 'MESSAGE_BLIND',
        'BANNED_WORD_ADD', 'BANNED_WORD_DELETE', 'NOTICE_CREATE', 'NOTICE_UPDATE', 'NOTICE_DELETE',
        'INQUIRY_ANSWER', 'INQUIRY_STATUS_CHANGE', 'REFUND', 'CURRENCY_GRANT', 'CURRENCY_REVOKE',
        'ROLE_CHANGE', 'FORCE_DISCONNECT')),
    CONSTRAINT ck_admin_actions_target_type CHECK (target_type IN (
        'USER', 'REPORT', 'CHAT_MESSAGE', 'BANNED_WORD', 'NOTICE', 'INQUIRY', 'PAYMENT'))
);

-- 목록은 최근 것부터 id로 쪽을 넘기고, 관리자·종류로 거른다.
CREATE INDEX idx_admin_actions_admin_id_id ON admin_actions (admin_id, id DESC);
CREATE INDEX idx_admin_actions_action_type_id ON admin_actions (action_type, id DESC);
-- 회원 상세에서 그 회원이 받은 조치를 찾는다.
CREATE INDEX idx_admin_actions_target ON admin_actions (target_type, target_id, id DESC);
