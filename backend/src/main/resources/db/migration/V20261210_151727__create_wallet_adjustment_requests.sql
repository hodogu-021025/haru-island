CREATE TABLE wallet_adjustment_requests (
    admin_id BIGINT NOT NULL REFERENCES users (id),
    request_id UUID NOT NULL,
    user_id BIGINT NOT NULL REFERENCES users (id),
    amount BIGINT NOT NULL,
    reason VARCHAR(200) NOT NULL,
    PRIMARY KEY (admin_id, request_id)
);
