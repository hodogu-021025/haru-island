-- 재화 내역과 관리자 조치를 DB에서도 잇는다 (#91 리뷰). admin_actions 테이블이 생겨서 V20261204_142740에 남긴 "외래 키를 붙인다"를 한다.
-- 관리자 지급·회수 내역은 그 조치 id가 꼭 있어야 한다 (충전·환불 내역에 주문이 꼭 있는 것과 같은 규칙).

ALTER TABLE currency_ledger
    ADD CONSTRAINT fk_currency_ledger_admin_action_id FOREIGN KEY (admin_action_id) REFERENCES admin_actions (id);

ALTER TABLE currency_ledger
    ADD CONSTRAINT ck_currency_ledger_admin_action CHECK (
        reason NOT IN ('ADMIN_GRANT', 'ADMIN_REVOKE') OR admin_action_id IS NOT NULL
    );
