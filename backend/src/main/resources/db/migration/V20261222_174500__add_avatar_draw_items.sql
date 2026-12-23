-- 캐릭터·펫 뽑기 (specs/shop.md "캐릭터·펫 뽑기"). 조개로 뽑아 가진 캐릭터·펫만 쓸 수 있다.
-- 기본 캐릭터(character-male-a, character-female-a)와 펫 없음은 누구나 쓸 수 있어 아이템으로 넣지 않는다 (AvatarCatalog.FREE_CHARACTERS).

ALTER TABLE items DROP CONSTRAINT ck_items_type;
ALTER TABLE items ADD CONSTRAINT ck_items_type CHECK (type IN ('THEME', 'AVATAR', 'ISLAND', 'CHARACTER', 'PET'));

-- 재화 내역에 뽑기(DRAW)를 더한다. 무엇이 나왔는지 알 수 있게 구매처럼 아이템이 있어야 한다.
ALTER TABLE currency_ledger DROP CONSTRAINT ck_currency_ledger_reason;
ALTER TABLE currency_ledger ADD CONSTRAINT ck_currency_ledger_reason CHECK (
    reason IN ('CHARGE', 'PURCHASE', 'DRAW', 'REFUND', 'REFUND_ROLLBACK', 'ADMIN_GRANT', 'ADMIN_REVOKE')
);
ALTER TABLE currency_ledger ADD CONSTRAINT ck_currency_ledger_draw_item CHECK (reason <> 'DRAW' OR item_id IS NOT NULL);

-- asset_key는 3D 모델 이름이다 (AvatarCatalog, frontend/src/features/world/assets.ts). 골라서 살 수는 없으므로 판매하지 않음(on_sale = FALSE)으로
-- 넣는다. 가격은 한 번 뽑는 값(AvatarDrawService.PRICE)과 같게 적어 둔다.
INSERT INTO items (name, type, price, asset_key, on_sale, created_at, updated_at)
VALUES
       ('남자 B', 'CHARACTER', 30, 'character-male-b', FALSE, now(), now()),
       ('남자 C', 'CHARACTER', 30, 'character-male-c', FALSE, now(), now()),
       ('남자 D', 'CHARACTER', 30, 'character-male-d', FALSE, now(), now()),
       ('남자 E', 'CHARACTER', 30, 'character-male-e', FALSE, now(), now()),
       ('남자 F', 'CHARACTER', 30, 'character-male-f', FALSE, now(), now()),
       ('남자 G', 'CHARACTER', 30, 'character-male-g', FALSE, now(), now()),
       ('여자 B', 'CHARACTER', 30, 'character-female-b', FALSE, now(), now()),
       ('여자 C', 'CHARACTER', 30, 'character-female-c', FALSE, now(), now()),
       ('여자 D', 'CHARACTER', 30, 'character-female-d', FALSE, now(), now()),
       ('여자 E', 'CHARACTER', 30, 'character-female-e', FALSE, now(), now()),
       ('여자 F', 'CHARACTER', 30, 'character-female-f', FALSE, now(), now()),
       ('외계인', 'CHARACTER', 30, 'character-alien', FALSE, now(), now()),
       ('기사', 'CHARACTER', 30, 'character-knight', FALSE, now(), now()),
       ('약탈자', 'CHARACTER', 30, 'character-raider', FALSE, now(), now()),
       ('로봇', 'CHARACTER', 30, 'character-robot', FALSE, now(), now()),
       ('군인', 'CHARACTER', 30, 'character-soldier', FALSE, now(), now()),
       ('일꾼', 'CHARACTER', 30, 'character-worker', FALSE, now(), now()),
       ('좀비', 'CHARACTER', 30, 'character-zombie', FALSE, now(), now()),
       ('강아지', 'PET', 30, 'animal-dog', FALSE, now(), now()),
       ('고양이', 'PET', 30, 'animal-cat', FALSE, now(), now()),
       ('토끼', 'PET', 30, 'animal-bunny', FALSE, now(), now()),
       ('판다', 'PET', 30, 'animal-panda', FALSE, now(), now()),
       ('펭귄', 'PET', 30, 'animal-penguin', FALSE, now(), now()),
       ('여우', 'PET', 30, 'animal-fox', FALSE, now(), now()),
       ('꿀벌', 'PET', 30, 'animal-bee', FALSE, now(), now()),
       ('병아리', 'PET', 30, 'animal-chick', FALSE, now(), now()),
       ('돼지', 'PET', 30, 'animal-pig', FALSE, now(), now()),
       ('소', 'PET', 30, 'animal-cow', FALSE, now(), now()),
       ('코알라', 'PET', 30, 'animal-koala', FALSE, now(), now()),
       ('북극곰', 'PET', 30, 'animal-polar', FALSE, now(), now()),
       ('사자', 'PET', 30, 'animal-lion', FALSE, now(), now()),
       ('호랑이', 'PET', 30, 'animal-tiger', FALSE, now(), now()),
       ('원숭이', 'PET', 30, 'animal-monkey', FALSE, now(), now()),
       ('코끼리', 'PET', 30, 'animal-elephant', FALSE, now(), now()),
       ('기린', 'PET', 30, 'animal-giraffe', FALSE, now(), now()),
       ('사슴', 'PET', 30, 'animal-deer', FALSE, now(), now()),
       ('비버', 'PET', 30, 'animal-beaver', FALSE, now(), now()),
       ('멧돼지', 'PET', 30, 'animal-hog', FALSE, now(), now()),
       ('앵무새', 'PET', 30, 'animal-parrot', FALSE, now(), now()),
       ('게', 'PET', 30, 'animal-crab', FALSE, now(), now()),
       ('물고기', 'PET', 30, 'animal-fish', FALSE, now(), now()),
       ('애벌레', 'PET', 30, 'animal-caterpillar', FALSE, now(), now());

-- 지금까지는 모두 무료로 고를 수 있었다. 이미 쓰고 있는 캐릭터·펫은 가진 것으로 넣어, 갑자기 못 쓰게 되지 않게 한다.
-- 탈퇴한 회원의 보유 아이템은 지우기로 했으므로 넣지 않는다.
INSERT INTO user_items (user_id, item_id, created_at, updated_at)
SELECT u.id, i.id, now(), now()
FROM users u
         JOIN items i ON (i.type = 'CHARACTER' AND i.asset_key = u.avatar_character)
    OR (i.type = 'PET' AND i.asset_key = u.avatar_pet)
WHERE u.status <> 'WITHDRAWN';
