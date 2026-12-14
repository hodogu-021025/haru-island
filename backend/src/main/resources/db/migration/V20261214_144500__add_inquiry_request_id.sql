ALTER TABLE inquiries ADD COLUMN request_id UUID;

CREATE UNIQUE INDEX uq_inquiries_user_request
    ON inquiries (user_id, request_id) WHERE request_id IS NOT NULL;
