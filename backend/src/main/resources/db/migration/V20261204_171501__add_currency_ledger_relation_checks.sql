-- 재화 내역의 관련 id 규칙. payments 테이블이 생겨서 payment_id에 외래 키를 붙이고,
-- 사유마다 꼭 있어야 하는 관련 id를 DB가 확인하게 한다 (#32 리뷰).

ALTER TABLE currency_ledger
    ADD CONSTRAINT fk_currency_ledger_payment_id FOREIGN KEY (payment_id) REFERENCES payments (id);

-- 구매 내역에는 산 아이템이 있어야 한다.
ALTER TABLE currency_ledger
    ADD CONSTRAINT ck_currency_ledger_purchase_item CHECK (reason <> 'PURCHASE' OR item_id IS NOT NULL);

-- 충전·환불·환불 되돌림 내역에는 관련 주문이 있어야 한다.
ALTER TABLE currency_ledger
    ADD CONSTRAINT ck_currency_ledger_payment CHECK (
        reason NOT IN ('CHARGE', 'REFUND', 'REFUND_ROLLBACK') OR payment_id IS NOT NULL
    );
