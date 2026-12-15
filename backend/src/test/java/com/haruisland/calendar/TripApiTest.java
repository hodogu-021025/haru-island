package com.haruisland.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.calendar.service.ScheduleService;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.RateLimitReset;
import com.jayway.jsonpath.JsonPath;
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
 * 여행 API (specs/trip.md): 목록·만들기·보기·고치기·지우기와 권한. 섬 멤버·섬장 확인은 진짜 IslandFacade를 탄다.
 *
 * <p>회원과 섬은 SQL로 넣고, 테스트마다 끝나면 되돌린다.
 */
@IntegrationTest
@Transactional
class TripApiTest {

    static final long OWNER = 9701;
    static final long MEMBER = 9702;
    static final long OTHER = 9703;
    static final long OUTSIDER = 9704;
    static final long LEFT = 9705;

    /** 12월 5일~6일 (1박 2일, 끝 날짜 미포함) */
    static final String JEJU = """
            {"title": "  제주 여행 🍊 ", "startDate": "2026-12-05", "endDate": "2026-12-07"}
            """;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    long islandId;
    String base;

    @BeforeEach
    void createIsland() {
        // 같은 회원으로 여러 번 만드는 테스트가 모여도 호출 횟수 한도에 걸리지 않게, 지난 테스트의 횟수를 지운다.
        RateLimitReset.clear(redisTemplate, "trip-create");
        insertUser(OWNER, "섬장");
        insertUser(MEMBER, "섬원");
        insertUser(OTHER, "다른섬원");
        insertUser(OUTSIDER, "외부인");
        insertUser(LEFT, "나간사람");
        islandId = insertIsland(OWNER);
        insertMember(islandId, OWNER, "OWNER");
        insertMember(islandId, MEMBER, "MEMBER");
        insertMember(islandId, OTHER, "MEMBER");
        base = "/api/islands/" + islandId + "/trips";
    }

    // ---------------------------------------------------------------- 만들기·보기

    @Test
    @DisplayName("섬원이 여행을 만들면 201이고, 제목은 앞뒤 공백을 빼고 일수와 권한을 함께 준다")
    void create() throws Exception {
        as(MEMBER, json(post(base), JEJU))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("제주 여행 🍊"))
                .andExpect(jsonPath("$.startDate").value("2026-12-05"))
                .andExpect(jsonPath("$.endDate").value("2026-12-07"))
                .andExpect(jsonPath("$.dayCount").value(2))
                .andExpect(jsonPath("$.authorId").value(MEMBER))
                .andExpect(jsonPath("$.authorName").value("섬원"))
                .andExpect(jsonPath("$.editable").value(true))
                .andExpect(jsonPath("$.deletable").value(true));
    }

    @Test
    @DisplayName("보기는 첫째 날부터 마지막 날까지 날짜와 함께 주고, 장소가 없는 날은 빈 목록이다")
    void detailHasEveryDay() throws Exception {
        long tripId = createTrip(MEMBER, JEJU);
        insertPlace(tripId, 2, 0, "협재해변");

        as(OTHER, get(base + "/" + tripId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trip.id").value(tripId))
                .andExpect(jsonPath("$.trip.editable").value(false))
                .andExpect(jsonPath("$.days", hasSize(2)))
                .andExpect(jsonPath("$.days[0].dayNumber").value(1))
                .andExpect(jsonPath("$.days[0].date").value("2026-12-05"))
                .andExpect(jsonPath("$.days[0].places", hasSize(0)))
                .andExpect(jsonPath("$.days[1].date").value("2026-12-06"))
                .andExpect(jsonPath("$.days[1].places[0].name").value("협재해변"))
                .andExpect(jsonPath("$.days[1].places[0].addedByName").value("섬원"));
    }

    @Test
    @DisplayName("기간은 끝이 시작보다 늦고 30일까지, 아니면 400 INVALID_INPUT")
    void period() throws Exception {
        as(MEMBER, json(post(base), trip("당일", "2026-12-05", "2026-12-05")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        as(MEMBER, json(post(base), trip("한 달", "2026-12-01", "2026-12-31"))).andExpect(status().isCreated());
        as(MEMBER, json(post(base), trip("한 달 하루", "2026-12-01", "2027-01-01"))).andExpect(status().isBadRequest());
        // 날 수가 int 범위를 넘는 끝 날짜도 400이다 (int로 줄이면 음수가 되어 검사를 통과했다).
        as(MEMBER, json(post(base), trip("아주 먼 날", "2026-12-01", "+6000000-01-01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("제목이 비었거나 50자를 넘으면 400이고 필드는 title, 날짜가 빠지면 그 필드")
    void invalidRequest() throws Exception {
        as(MEMBER, json(post(base), trip(" ", "2026-12-05", "2026-12-07")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("여행 이름을 입력해 주세요"));
        as(MEMBER, json(post(base), trip("🍊".repeat(51), "2026-12-05", "2026-12-07")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        as(MEMBER, json(post(base), trip("🍊".repeat(50), "2026-12-05", "2026-12-07")))
                .andExpect(status().isCreated());
        as(MEMBER, json(post(base), "{\"title\": \"제주\", \"startDate\": \"2026-12-05\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("endDate"));
    }

    @Test
    @DisplayName("섬 멤버가 아니면 403 NOT_ISLAND_MEMBER, 다른 섬의 여행 번호면 404")
    void membership() throws Exception {
        long tripId = createTrip(MEMBER, JEJU);
        as(OUTSIDER, get(base + "/" + tripId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ISLAND_MEMBER"));
        as(OUTSIDER, json(post(base), JEJU)).andExpect(status().isForbidden());

        long otherIsland = insertIsland(OUTSIDER);
        insertMember(otherIsland, OUTSIDER, "OWNER");
        as(OUTSIDER, get("/api/islands/" + otherIsland + "/trips/" + tripId)).andExpect(status().isNotFound());
        as(OUTSIDER, delete("/api/islands/" + otherIsland + "/trips/" + tripId)).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- 목록

    @Test
    @DisplayName("목록은 기간과 겹치는 여행만 시작 순서로 주고, 장소는 담지 않는다")
    void listOverlapping() throws Exception {
        createTrip(MEMBER, trip("12월 말", "2026-12-30", "2027-01-02"));
        createTrip(MEMBER, JEJU);
        createTrip(MEMBER, trip("1월", "2027-01-10", "2027-01-12"));

        list("2026-12-01", "2027-01-01")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].title").value("제주 여행 🍊"))
                .andExpect(jsonPath("$.items[1].title").value("12월 말"))
                .andExpect(jsonPath("$.items[0].days").doesNotExist());
        // 끝 날짜는 포함하지 않으므로 12-07부터 보면 제주 여행은 없다.
        list("2026-12-07", "2026-12-08").andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    @DisplayName("조회 기간은 to가 from보다 늦고 62일 이하여야 한다")
    void listRange() throws Exception {
        list("2026-12-01", "2026-12-01").andExpect(status().isBadRequest());
        list("2026-10-01", "2026-12-02").andExpect(status().isOk());
        list("2026-10-01", "2026-12-03").andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- 고치기·지우기 권한

    @Test
    @DisplayName("만든 사람과 섬장만 고치고 지울 수 있고, 다른 섬원은 403 TRIP_FORBIDDEN")
    void permission() throws Exception {
        long tripId = createTrip(MEMBER, JEJU);
        String renamed = trip("제주 가족 여행", "2026-12-05", "2026-12-08");

        as(OTHER, json(patch(base + "/" + tripId), renamed))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TRIP_FORBIDDEN"));
        as(OTHER, delete(base + "/" + tripId)).andExpect(status().isForbidden());

        as(MEMBER, json(patch(base + "/" + tripId), renamed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("제주 가족 여행"))
                .andExpect(jsonPath("$.dayCount").value(3));
        as(OWNER, json(patch(base + "/" + tripId), JEJU)).andExpect(status().isOk());

        as(OWNER, listRequest("2026-12-01", "2027-01-01"))
                .andExpect(jsonPath("$.items[0].editable").value(true))
                .andExpect(jsonPath("$.items[0].deletable").value(true));
        as(OTHER, listRequest("2026-12-01", "2027-01-01"))
                .andExpect(jsonPath("$.items[0].editable").value(false));

        as(OWNER, delete(base + "/" + tripId)).andExpect(status().isNoContent());
        as(MEMBER, get(base + "/" + tripId)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("만든 사람이 섬을 나갔으면 '나간 섬원'으로 보이고 섬장만 고치거나 지운다")
    void leftAuthor() throws Exception {
        long tripId = insertTrip(LEFT); // 섬원일 때 만들었고, 지금은 island_members에 없다

        as(OWNER, get(base + "/" + tripId))
                .andExpect(jsonPath("$.trip.authorName").value(ScheduleService.LEFT_MEMBER_NAME))
                .andExpect(jsonPath("$.trip.editable").value(true));
        as(MEMBER, get(base + "/" + tripId))
                .andExpect(jsonPath("$.trip.editable").value(false));
        as(LEFT, delete(base + "/" + tripId)).andExpect(status().isForbidden());
        as(OWNER, delete(base + "/" + tripId)).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("만든 사람이 탈퇴했으면 '탈퇴한 사용자'로 보인다")
    void withdrawnAuthor() throws Exception {
        long tripId = insertTrip(LEFT);
        // 같은 테스트 트랜잭션에서 회원을 먼저 읽으면 바뀐 상태가 보이지 않으므로, 읽기 전에 탈퇴시킨다.
        jdbcTemplate.update(
                "UPDATE users SET nickname = NULL, status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", LEFT);

        as(OWNER, get(base + "/" + tripId))
                .andExpect(jsonPath("$.trip.authorName").value("탈퇴한 사용자"));
    }

    @Test
    @DisplayName("기간을 줄였는데 줄어든 날에 장소가 남아 있으면 409 TRIP_DAY_NOT_EMPTY, 비어 있으면 줄일 수 있다")
    void shrinkPeriod() throws Exception {
        long tripId = createTrip(MEMBER, trip("2박 3일", "2026-12-05", "2026-12-08"));
        insertPlace(tripId, 3, 0, "공항");

        as(MEMBER, json(patch(base + "/" + tripId), JEJU))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRIP_DAY_NOT_EMPTY"));

        jdbcTemplate.update("DELETE FROM trip_places WHERE trip_id = ?", tripId);
        insertPlace(tripId, 2, 0, "협재해변");
        as(MEMBER, json(patch(base + "/" + tripId), JEJU))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dayCount").value(2));
        // 시작일을 옮겨도 장소는 같은 "둘째 날"에 남는다.
        as(MEMBER, json(patch(base + "/" + tripId), trip("제주", "2026-12-20", "2026-12-22")))
                .andExpect(status().isOk());
        as(MEMBER, get(base + "/" + tripId))
                .andExpect(jsonPath("$.days[1].date").value("2026-12-21"))
                .andExpect(jsonPath("$.days[1].places[0].name").value("협재해변"));
    }

    @Test
    @DisplayName("여행을 지우면 장소도 함께 지워진다")
    void deleteRemovesPlaces() throws Exception {
        long tripId = createTrip(MEMBER, JEJU);
        insertPlace(tripId, 1, 0, "공항");
        insertPlace(tripId, 2, 0, "협재해변");

        as(MEMBER, delete(base + "/" + tripId)).andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM trip_places WHERE trip_id = ?", Integer.class, tripId))
                .isZero();
    }

    @Test
    @DisplayName("로그인하지 않으면 401")
    void unauthenticated() throws Exception {
        mockMvc.perform(get(base).param("from", "2026-12-01").param("to", "2026-12-08"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- 도우미

    private ResultActions list(String from, String to) throws Exception {
        return as(MEMBER, listRequest(from, to));
    }

    private MockHttpServletRequestBuilder listRequest(String from, String to) {
        return get(base).param("from", from).param("to", to);
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        var auth = new UsernamePasswordAuthenticationToken(new AuthUser(userId, Role.USER), null, List.of());
        return mockMvc.perform(request.with(authentication(auth)));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String trip(String title, String startDate, String endDate) {
        return "{\"title\": \"" + title + "\", \"startDate\": \"" + startDate + "\", \"endDate\": \"" + endDate + "\"}";
    }

    private long createTrip(long userId, String body) throws Exception {
        String response = as(userId, json(post(base), body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private long insertTrip(long authorId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO trips (island_id, author_id, title, start_date, end_date, created_at, updated_at)"
                        + " VALUES (?, ?, '남은 여행', DATE '2026-12-05', DATE '2026-12-07', now(), now()) RETURNING id",
                Long.class,
                islandId,
                authorId);
    }

    private void insertPlace(long tripId, int day, int position, String name) {
        jdbcTemplate.update(
                "INSERT INTO trip_places (trip_id, day_number, position, kakao_place_id, name, latitude, longitude,"
                        + " added_by, created_at, updated_at) VALUES (?, ?, ?, '123', ?, 33.39, 126.24, ?, now(), now())",
                tripId,
                day,
                position,
                name,
                MEMBER);
    }

    private long insertIsland(long ownerId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '테스트 섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                ownerId);
    }

    private void insertUser(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
    }

    private void insertMember(long island, long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at)"
                        + " VALUES (?, ?, ?, now(), now())",
                island,
                userId,
                role);
    }
}
