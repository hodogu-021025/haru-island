-- 회원. 다른 기능의 테이블은 user_id BIGINT NOT NULL REFERENCES users (id) 로 가리킨다.
-- 회원은 지우지 않고 탈퇴하면 익명화(status = 'WITHDRAWN')하므로, 외래 키가 깨지지 않는다.
CREATE TABLE users (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email           VARCHAR(255),
    password_hash   VARCHAR(100),
    nickname        VARCHAR(12),
    role            VARCHAR(20) NOT NULL,
    status          VARCHAR(20) NOT NULL,
    suspended_until TIMESTAMPTZ,
    withdrawn_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,

    CONSTRAINT ck_users_role CHECK (role IN ('USER', 'ADMIN')),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'WITHDRAWN')),

    -- 자체 가입 회원은 이메일과 비밀번호가 모두 있고, 구글로만 가입한 회원은 둘 다 없다.
    CONSTRAINT ck_users_email_password CHECK ((email IS NULL) = (password_hash IS NULL)),

    -- 이메일은 소문자·앞뒤 공백 제거, 닉네임은 앞뒤 공백 제거와 NFC 정규화를 한 값만 저장한다 (User.normalize*).
    CONSTRAINT ck_users_email_normalized CHECK (email = lower(btrim(email))),
    CONSTRAINT ck_users_nickname_normalized CHECK (nickname = btrim(nickname) AND nickname IS NFC NORMALIZED),
    CONSTRAINT ck_users_nickname_length CHECK (char_length(nickname) BETWEEN 2 AND 12),

    -- 탈퇴하면 이메일·비밀번호·닉네임을 비우고 탈퇴 시각을 남긴다. 탈퇴가 아니면 닉네임이 반드시 있다.
    CONSTRAINT ck_users_withdrawn CHECK (
        (status = 'WITHDRAWN' AND email IS NULL AND password_hash IS NULL AND nickname IS NULL AND withdrawn_at IS NOT NULL)
        OR (status <> 'WITHDRAWN' AND nickname IS NOT NULL AND withdrawn_at IS NULL)
    ),

    -- 정지 기한은 정지 상태일 때만 있다. 정지 상태인데 비어 있으면 기한 없는 정지다.
    CONSTRAINT ck_users_suspended_until CHECK (status = 'SUSPENDED' OR suspended_until IS NULL)
);

-- NULL은 여러 개 허용되므로 구글 전용 회원과 탈퇴 회원이 여럿 있어도 된다.
CREATE UNIQUE INDEX uk_users_email ON users (email);

-- 닉네임은 대소문자를 무시하고 중복을 막는다 (Minsu와 minsu는 같은 닉네임). 화면에는 입력한 모양 그대로 보인다.
CREATE UNIQUE INDEX uk_users_nickname ON users (lower(nickname));
