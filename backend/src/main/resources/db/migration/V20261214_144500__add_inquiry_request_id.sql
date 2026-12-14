ALTER TABLE inquiries ADD COLUMN request_id UUID;

CREATE UNIQUE INDEX uk_inquiries_user_id_request_id
    ON inquiries (user_id, request_id) WHERE request_id IS NOT NULL;
