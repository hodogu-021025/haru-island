-- 3D 섬에서 보이는 내 아바타 캐릭터와 따라다니는 펫 (specs/auth.md "아바타 캐릭터·펫").
-- 고를 수 있는 이름 목록은 코드(AvatarCatalog)가 검사하고, DB는 모양만 확인한다. 모델을 늘릴 때마다 마이그레이션을 고치지 않기 위해서다.
-- 기존 회원은 기본 캐릭터, 펫 없음으로 채워진다.
ALTER TABLE users
    ADD COLUMN avatar_character VARCHAR(40) NOT NULL DEFAULT 'character-male-a',
    ADD COLUMN avatar_pet       VARCHAR(40);

ALTER TABLE users
    ADD CONSTRAINT ck_users_avatar_character CHECK (avatar_character ~ '^character-[a-z]+(-[a-z])?$'),
    ADD CONSTRAINT ck_users_avatar_pet CHECK (avatar_pet IS NULL OR avatar_pet ~ '^animal-[a-z]+$');
