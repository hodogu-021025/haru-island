package com.haruisland.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.RateLimitReset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * 일정·여행 만들기와 장소 담기의 호출 횟수 제한 (specs/rate-limit.md). 한도는 application.yml 값을 그대로 읽어 쓴다 (숫자를 바꿔도 테스트를
 * 고치지 않게).
 */
@IntegrationTest
@Transactional
class CalendarRateLimitTest {

    static final long OWNER = 8001;
    static final long MEMBER = 8002;
    static final long OUTSIDER = 8003;

    static final String SCHEDULE = """
            {"title": "회의", "allDay": true, "startDate": "2026-12-05", "endDate": "2026-12-06"}
            """;
    static final String TRIP = """
            {"title": "제주", "startDate": "2026-12-05", "endDate": "2026-12-08"}
            """;
    static final String PLACE = """
            {"dayNumber": 1, "kakaoPlaceId": "8259425", "name": "협재해변", "latitude": 33.394, "longitude": 126.239}
            """;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    RateLimitProperties rateLimits;

    Long islandId;
    String schedules;
    String trips;

    @BeforeEach
    void createIsland() {
        RateLimitReset.clear(redisTemplate, "schedule-create", "trip-create", "trip-place-add");
        insertUser(OWNER, "제한섬장");
        insertUser(MEMBER, "제한섬원");
        insertUser(OUTSIDER, "제한외부인");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '제한 섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                OWNER);
        insertMember(OWNER, "OWNER");
        insertMember(MEMBER, "MEMBER");
        schedules = "/api/islands/" + islandId + "/schedules";
        trips = "/api/islands/" + islandId + "/trips";
    }

    @Test
    @DisplayName("일정은 한 사람이 한도만큼 만들고, 그다음은 429 TOO_MANY_REQUESTS. 다른 섬원은 따로 센다")
    void scheduleCreate() throws Exception {
        int limit = rateLimits.scheduleCreate().limit();
        for (int i = 0; i < limit; i++) {
            as(MEMBER, json(post(schedules), SCHEDULE)).andExpect(status().isCreated());
        }
        as(MEMBER, json(post(schedules), SCHEDULE))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        as(OWNER, json(post(schedules), SCHEDULE)).andExpect(status().isCreated());

        assertThat(count("schedules")).isEqualTo(limit + 1);
    }

    @Test
    @DisplayName("섬원이 아니거나 입력이 틀려 거절된 일정 요청은 세지 않는다")
    void rejectedScheduleIsNotCounted() throws Exception {
        int limit = rateLimits.scheduleCreate().limit();
        String wrongPeriod = SCHEDULE.replace("2026-12-06", "2026-12-05");
        for (int i = 0; i < limit; i++) {
            as(OUTSIDER, json(post(schedules), SCHEDULE)).andExpect(status().isForbidden());
            as(MEMBER, json(post(schedules), wrongPeriod)).andExpect(status().isBadRequest());
        }
        as(MEMBER, json(post(schedules), SCHEDULE)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("여행은 한 사람이 한도만큼 만들고, 그다음은 429")
    void tripCreate() throws Exception {
        int limit = rateLimits.tripCreate().limit();
        for (int i = 0; i < limit; i++) {
            as(MEMBER, json(post(trips), TRIP)).andExpect(status().isCreated());
        }
        as(MEMBER, json(post(trips), TRIP))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));

        assertThat(count("trips")).isEqualTo(limit);
    }

    @Test
    @DisplayName("장소는 한 사람이 한도만큼 담고, 그다음은 429. 100곳이 차서 받은 409는 세지 않는다")
    void tripPlaceAdd() throws Exception {
        int limit = rateLimits.tripPlaceAdd().limit();
        long fullTrip = insertTrip();
        for (int i = 0; i < 100; i++) {
            insertPlace(fullTrip, i);
        }
        String fullPlaces = trips + "/" + fullTrip + "/places";
        for (int i = 0; i < limit; i++) {
            as(MEMBER, json(post(fullPlaces), PLACE))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("TRIP_PLACE_LIMIT_EXCEEDED"));
        }

        String places = trips + "/" + insertTrip() + "/places";
        for (int i = 0; i < limit; i++) {
            as(MEMBER, json(post(places), PLACE)).andExpect(status().isCreated());
        }
        as(MEMBER, json(post(places), PLACE))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        var auth = new UsernamePasswordAuthenticationToken(new AuthUser(userId, Role.USER), null, List.of());
        return mockMvc.perform(request.with(authentication(auth)));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE island_id = ?", Integer.class, islandId);
    }

    private long insertTrip() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO trips (island_id, author_id, title, start_date, end_date, created_at, updated_at)"
                        + " VALUES (?, ?, '제주', DATE '2026-12-05', DATE '2026-12-08', now(), now()) RETURNING id",
                Long.class,
                islandId,
                OWNER);
    }

    private void insertPlace(long tripId, int position) {
        jdbcTemplate.update(
                "INSERT INTO trip_places (trip_id, day_number, position, kakao_place_id, name, latitude, longitude,"
                        + " added_by, created_at, updated_at) VALUES (?, 1, ?, '1', ?, 33.39, 126.24, ?, now(), now())",
                tripId,
                position,
                "장소" + position,
                OWNER);
    }

    private void insertUser(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
    }

    private void insertMember(long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at)"
                        + " VALUES (?, ?, ?, now(), now())",
                islandId,
                userId,
                role);
    }
}
