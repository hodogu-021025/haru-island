-- 처음 판매하는 상품 (specs/shop.md의 예시: 패키지 1개, 섬 테마 2개).
-- 재화 이름은 "조개". 테마 가격은 명세에 없어서 임시값(50조개)이다. 바꿀 때는 이 파일을 고치지 않고 새 파일에서 UPDATE한다.

INSERT INTO currency_packages (name, currency_amount, price, created_at, updated_at)
VALUES ('조개 100개', 100, 1000, now(), now());

-- asset_key는 3D 화면이 하늘·바다·조명 색을 고를 때 쓰는 테마 이름이다.
INSERT INTO items (name, type, price, asset_key, created_at, updated_at)
VALUES ('노을', 'THEME', 50, 'sunset', now(), now()),
       ('밤바다', 'THEME', 50, 'night', now(), now());
