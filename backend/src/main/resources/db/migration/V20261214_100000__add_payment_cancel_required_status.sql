ALTER TABLE payments
    DROP CONSTRAINT ck_payments_status,
    ADD CONSTRAINT ck_payments_status
        CHECK (status IN ('READY', 'DONE', 'FAILED', 'REFUNDING', 'CANCEL_REQUIRED', 'CANCELED'));
