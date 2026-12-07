-- 섬의 여행 계획 (specs/trip.md). 여행 하나에 몇째 날마다 갈 곳을 순서대로 담는다.
CREATE TABLE trips (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    island_id  BIGINT       NOT NULL,
    author_id  BIGINT       NOT NULL,
    title      VARCHAR(50)  NOT NULL,
    start_date DATE         NOT NULL,
    end_date   DATE         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,

    -- 섬이 지워지면(섬장 탈퇴) 그 섬의 여행도 함께 지운다.
    CONSTRAINT fk_trips_island_id FOREIGN KEY (island_id) REFERENCES islands (id) ON DELETE CASCADE,
    -- 회원은 익명화로 남으므로, 만든 사람이 탈퇴해도 여행은 남는다 ("탈퇴한 사용자"로 표시).
    CONSTRAINT fk_trips_author_id FOREIGN KEY (author_id) REFERENCES users (id),

    CONSTRAINT ck_trips_title CHECK (title = btrim(title) AND char_length(title) >= 1),
    -- 끝 날짜는 포함하지 않는다 (12월 5일~6일 1박 2일은 start 12-05, end 12-07). 기간은 최대 30일.
    CONSTRAINT ck_trips_date_range CHECK (end_date > start_date AND end_date - start_date <= 30)
);

-- 캘린더 한 화면 범위 조회(섬 + 기간)용.
CREATE INDEX idx_trips_island_id_start_date ON trips (island_id, start_date);

CREATE TABLE trip_places (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    trip_id        BIGINT           NOT NULL,
    -- 날짜가 아니라 몇째 날(1부터)로 저장한다. 여행 시작일을 옮겨도 같은 "둘째 날"에 남는다.
    day_number     INT              NOT NULL,
    -- 그 날 안의 순서 (0부터).
    position       INT              NOT NULL,
    kakao_place_id VARCHAR(20)      NOT NULL,
    name           VARCHAR(100)     NOT NULL,
    address        VARCHAR(200),
    latitude       DOUBLE PRECISION NOT NULL,
    longitude      DOUBLE PRECISION NOT NULL,
    memo           VARCHAR(100),
    added_by       BIGINT           NOT NULL,
    created_at     TIMESTAMPTZ      NOT NULL,
    updated_at     TIMESTAMPTZ      NOT NULL,

    CONSTRAINT fk_trip_places_trip_id FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
    CONSTRAINT fk_trip_places_added_by FOREIGN KEY (added_by) REFERENCES users (id),

    -- 순서 번호가 겹치지 않게 한다. 순서를 바꿀 때 한 트랜잭션 안에서 번호를 서로 맞바꾸므로 커밋 때 확인한다.
    CONSTRAINT uk_trip_places_trip_id_day_number_position
        UNIQUE (trip_id, day_number, position) DEFERRABLE INITIALLY DEFERRED,

    CONSTRAINT ck_trip_places_day_number CHECK (day_number >= 1),
    CONSTRAINT ck_trip_places_position CHECK (position >= 0),
    CONSTRAINT ck_trip_places_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_trip_places_longitude CHECK (longitude BETWEEN -180 AND 180),
    -- 사용자 입력처럼 다루는 값은 앞뒤 공백을 뺀 값만 저장하고, 비었으면 NULL로 둔다.
    CONSTRAINT ck_trip_places_name CHECK (name = btrim(name) AND char_length(name) >= 1),
    CONSTRAINT ck_trip_places_address CHECK (address = btrim(address) AND char_length(address) >= 1),
    CONSTRAINT ck_trip_places_memo CHECK (memo = btrim(memo) AND char_length(memo) >= 1)
);
