package com.haruisland.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.calendar.domain.CalendarErrorCode;
import com.haruisland.calendar.dto.TripDayOrderRequest;
import com.haruisland.calendar.dto.TripPlaceRequest;
import com.haruisland.calendar.service.TripPlaceService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 여러 섬원이 같은 여행을 동시에 고칠 때 (specs/trip.md "여러 사람이 동시에 고칠 때"). 여행 행 잠금 덕분에 순서 번호가 겹치지 않고 100곳을 넘지
 * 않는지 실제로 커밋하며 확인한다.
 *
 * <p>트랜잭션으로 감싸지 않으므로 순서 번호 unique 제약(커밋 때 확인)도 실제로 검사된다. 넣은 데이터는 끝날 때 직접 지운다.
 */
@IntegrationTest
class TripPlaceConcurrencyTest {

    // 테스트끼리 회원 번호가 겹치지 않게 클래스마다 다른 번호대를 쓴다 (CONVENTIONS.md "백엔드 테스트").
    static final long OWNER = 9601;
    static final long MEMBER = 9602;

    @Autowired
    TripPlaceService tripPlaceService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    long islandId;
    long tripId;

    @BeforeEach
    void setUp() {
        for (long id : new long[] {OWNER, MEMBER}) {
            jdbcTemplate.update(
                    "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                            + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                    id,
                    "동시" + id);
        }
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '동시 섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                OWNER);
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at) VALUES"
                        + " (?, ?, 'OWNER', now(), now()), (?, ?, 'MEMBER', now(), now())",
                islandId,
                OWNER,
                islandId,
                MEMBER);
        tripId = jdbcTemplate.queryForObject(
                "INSERT INTO trips (island_id, author_id, title, start_date, end_date, created_at, updated_at)"
                        + " VALUES (?, ?, '동시 여행', DATE '2026-12-05', DATE '2026-12-07', now(), now()) RETURNING id",
                Long.class,
                islandId,
                OWNER);
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM trips WHERE id = ?", tripId); // 장소는 함께 지워진다
        jdbcTemplate.update("DELETE FROM island_members WHERE island_id = ?", islandId);
        jdbcTemplate.update("DELETE FROM islands WHERE id = ?", islandId);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?)", OWNER, MEMBER);
    }

    @Test
    @DisplayName("여덟 명이 같은 날에 동시에 담아도 순서 번호가 0~7로 겹치지 않는다")
    void concurrentAdds() throws Exception {
        List<String> outcomes = runAtOnce(8, i -> add(1, "장소" + i));

        assertThat(outcomes).containsOnly("OK");
        assertThat(jdbcTemplate.queryForList(
                        "SELECT position FROM trip_places WHERE trip_id = ? AND day_number = 1 ORDER BY position",
                        Integer.class,
                        tripId))
                .containsExactly(0, 1, 2, 3, 4, 5, 6, 7);
    }

    @Test
    @DisplayName("99곳일 때 두 명이 동시에 담으면 하나만 들어가 100곳을 넘지 않는다")
    void concurrentAddsAtLimit() throws Exception {
        for (int i = 0; i < 99; i++) {
            jdbcTemplate.update(
                    "INSERT INTO trip_places (trip_id, day_number, position, kakao_place_id, name, latitude, longitude,"
                            + " added_by, created_at, updated_at) VALUES (?, ?, ?, '1', ?, 33.3, 126.2, ?, now(), now())",
                    tripId,
                    1 + i % 2,
                    i / 2,
                    "장소" + i,
                    MEMBER);
        }

        List<String> outcomes = runAtOnce(2, i -> add(2, "마지막" + i));

        assertThat(outcomes).containsExactlyInAnyOrder("OK", CalendarErrorCode.TRIP_PLACE_LIMIT_EXCEEDED.code());
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM trip_places WHERE trip_id = ?", Integer.class, tripId))
                .isEqualTo(100);
    }

    @Test
    @DisplayName("한 사람이 순서를 바꾸는 사이 다른 사람이 같은 날에 담으면, 늦은 쪽 순서 바꾸기는 409이고 번호는 겹치지 않는다")
    void reorderWhileAdding() throws Exception {
        long a = Long.parseLong(add(1, "A"));
        long b = Long.parseLong(add(1, "B"));

        List<String> outcomes = runAtOnce(2, i -> i == 0 ? add(1, "C") : reorder(List.of(b, a)));

        // 어느 쪽이 먼저 잠금을 잡느냐에 따라 순서 바꾸기가 성공하거나 409가 된다. 어느 쪽이든 번호는 0~2다.
        assertThat(outcomes.get(1)).isIn("OK", "CONFLICT");
        assertThat(jdbcTemplate.queryForList(
                        "SELECT position FROM trip_places WHERE trip_id = ? AND day_number = 1 ORDER BY position",
                        Integer.class,
                        tripId))
                .containsExactly(0, 1, 2);
    }

    private String add(int day, String name) {
        try {
            return String.valueOf(tripPlaceService
                    .add(islandId, tripId, MEMBER, new TripPlaceRequest(day, "1", name, null, 33.3, 126.2, null))
                    .id());
        } catch (BusinessException e) {
            return e.getErrorCode().code();
        }
    }

    private String reorder(List<Long> placeIds) {
        try {
            tripPlaceService.reorder(islandId, tripId, 1, MEMBER, new TripDayOrderRequest(placeIds));
            return "OK";
        } catch (BusinessException e) {
            return e.getErrorCode().code();
        }
    }

    /** 작업들을 동시에 시작하고 결과를 순서대로 모은다. 장소를 담은 결과는 id 대신 "OK"로 바꾼다. */
    private List<String> runAtOnce(int count, Task task) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(count);
        try {
            CountDownLatch ready = new CountDownLatch(count);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                Callable<String> call = () -> {
                    ready.countDown();
                    start.await();
                    return task.run(index);
                };
                futures.add(executor.submit(call));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> future : futures) {
                String outcome = future.get(20, TimeUnit.SECONDS);
                outcomes.add(outcome.chars().allMatch(Character::isDigit) ? "OK" : outcome);
            }
            return outcomes;
        } finally {
            executor.shutdownNow();
        }
    }

    @FunctionalInterface
    private interface Task {
        String run(int index);
    }
}
