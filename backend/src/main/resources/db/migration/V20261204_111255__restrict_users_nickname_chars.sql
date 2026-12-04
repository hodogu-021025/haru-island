-- 닉네임은 완성형 한글(가~힣)·영문·숫자만 쓴다 (가입 API의 입력 검증과 같은 규칙).
-- 공백·특수문자·이모지·자모, 보이지 않는 문자로 남을 흉내 내는 이름을 DB에서도 막는다.
-- 탈퇴 회원은 닉네임이 NULL이라 이 제약에 걸리지 않는다.
ALTER TABLE users
    ADD CONSTRAINT ck_users_nickname_chars CHECK (nickname ~ '^[가-힣A-Za-z0-9]+$');
