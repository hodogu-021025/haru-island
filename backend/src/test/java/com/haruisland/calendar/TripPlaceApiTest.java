package com.haruisland.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * 여행 장소 API (specs/trip.md): 추가·옮기기·메모·삭제·순서 바꾸기. 섬원 모두가 편집할 수 있고, 그 날의 순서 번호는 0부터 빈틈없이 이어진다.
 *
 * <p>여행은 섬장이 만든 2박 3일(12/5~12/7)이고, 장소는 주로 섬원이 편집한다.
 */
@IntegrationTest
@Transactional
class TripPlaceApiTest {

    static final long OWNER = 9301;
    static final long MEMBER = 9302;
    static final long OUTSIDER = 9303;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    long islandId;
    long tripId;
    String places;

    @BeforeEach
    void createTrip() {
        // 같은 회원으로 여러 번 만드는 테스트가 모여도 호출 횟수 한도에 걸리지 않게, 지난 테스트의 횟수를 지운다.
        RateLimitReset.clear(redisTemplate, "trip-create", "trip-place-add");
        insertUser(OWNER, "섬장");
        insertUser(MEMBER, "섬원");
        insertUser(OUTSIDER, "외부인");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '테스트 섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                OWNER);
        insertMember(OWNER, "OWNER");
        insertMember(MEMBER, "MEMBER");
        tripId = jdbcTemplate.queryForObject(
                "INSERT INTO trips (island_id, author_id, title, start_date, end_date, created_at, updated_at)"
                        + " VALUES (?, ?, '제주', DATE '2026-12-05', DATE '2026-12-08', now(), now()) RETURNING id",
                Long.class,
                islandId,
                OWNER);
        places = "/api/islands/" + islandId + "/trips/" + tripId + "/places";
    }

    // ---------------------------------------------------------------- 추가

    @Test
    @DisplayName("섬원이 남의 여행에도 장소를 담을 수 있고, 그 날의 맨 뒤에 붙으며 이름·주소·메모는 앞뒤 공백을 뺀다")
    void add() throws Exception {
        as(MEMBER, json(post(places), place(1, "  협재해변 ", " 제주 한림읍 ", "  ")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dayNumber").value(1))
                .andExpect(jsonPath("$.position").value(0))
                .andExpect(jsonPath("$.kakaoPlaceId").value("8259425"))
                .andExpect(jsonPath("$.name").value("협재해변"))
                .andExpect(jsonPath("$.address").value("제주 한림읍"))
                .andExpect(jsonPath("$.latitude").value(33.394))
                .andExpect(jsonPath("$.longitude").value(126.239))
                .andExpect(jsonPath("$.memo").value(nullValue()))
                .andExpect(jsonPath("$.addedById").value(MEMBER))
                .andExpect(jsonPath("$.addedByName").value("섬원"));
        as(OWNER, json(post(places), place(1, "한림공원", null, "점심 먹고")))
                .andExpect(jsonPath("$.position").value(1))
                .andExpect(jsonPath("$.memo").value("점심 먹고"));
        as(MEMBER, json(post(places), place(2, "성산일출봉", null, null)))
                .andExpect(jsonPath("$.position").value(0));

        assertThat(order(1)).containsExactly("협재해변", "한림공원");
    }

    @Test
    @DisplayName("여행 일수 밖의 날이면 400 INVALID_INPUT")
    void dayOutOfTrip() throws Exception {
        as(MEMBER, json(post(places), place(4, "공항", null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        as(MEMBER, json(post(places), place(0, "공항", null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("dayNumber"));
    }

    @Test
    @DisplayName("이름이 없거나 100자를 넘거나, 장소 번호·좌표가 이상하면 400이고 어느 값인지 알려 준다")
    void invalidPlace() throws Exception {
        expectField(place(1, " ", null, null), "name");
        // 전각 공백(U+3000)만 든 이름: @NotBlank(trim 기준)는 통과시켜 엔티티의 null 검사에서 500이 났다.
        expectField(place(1, "\u3000", null, null), "name");
        expectField(place(1, "가".repeat(101), null, null), "name");
        expectField(place(1, "협재", null, "🍊".repeat(101)), "memo");
        expectField("""
                {"dayNumber": 1, "kakaoPlaceId": "abc", "name": "협재", "latitude": 33.3, "longitude": 126.2}
                """, "kakaoPlaceId");
        expectField("""
                {"dayNumber": 1, "kakaoPlaceId": "1", "name": "협재", "latitude": 91, "longitude": 126.2}
                """, "latitude");
        expectField("""
                {"dayNumber": 1, "kakaoPlaceId": "1", "name": "협재", "latitude": 33.3}
                """, "longitude");
        as(MEMBER, json(post(places), place(1, "가".repeat(100), null, "🍊".repeat(100))))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("여행에 이미 100곳이 있으면 409 TRIP_PLACE_LIMIT_EXCEEDED")
    void limit() throws Exception {
        for (int i = 0; i < 100; i++) {
            insertPlace(1 + i % 3, i / 3, "장소" + i);
        }
        as(MEMBER, json(post(places), place(1, "101번째", null, null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRIP_PLACE_LIMIT_EXCEEDED"));
    }

    @Test
    @DisplayName("섬 멤버가 아니면 403, 다른 여행의 장소 번호면 404")
    void membershipAndOwnership() throws Exception {
        long placeId = addPlace(1, "협재해변");
        as(OUTSIDER, json(post(places), place(1, "공항", null, null))).andExpect(status().isForbidden());
        as(OUTSIDER, delete(places + "/" + placeId)).andExpect(status().isForbidden());

        long otherTrip = jdbcTemplate.queryForObject(
                "INSERT INTO trips (island_id, author_id, title, start_date, end_date, created_at, updated_at)"
                        + " VALUES (?, ?, '부산', DATE '2026-12-20', DATE '2026-12-22', now(), now()) RETURNING id",
                Long.class,
                islandId,
                OWNER);
        String otherPlaces = "/api/islands/" + islandId + "/trips/" + otherTrip + "/places";
        as(MEMBER, delete(otherPlaces + "/" + placeId)).andExpect(status().isNotFound());
        as(MEMBER, json(patch(otherPlaces + "/" + placeId), "{\"memo\": \"x\"}"))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- 고치기·옮기기·지우기

    @Test
    @DisplayName("메모를 고치고, 빈 문자열을 보내면 메모를 지운다. 보내지 않은 값은 그대로다")
    void memo() throws Exception {
        long placeId = addPlace(1, "협재해변");

        as(OWNER, json(patch(places + "/" + placeId), "{\"memo\": \"  해 질 때 \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memo").value("해 질 때"))
                .andExpect(jsonPath("$.dayNumber").value(1));
        as(OWNER, json(patch(places + "/" + placeId), "{}"))
                .andExpect(jsonPath("$.memo").value("해 질 때"));
        as(OWNER, json(patch(places + "/" + placeId), "{\"memo\": \"\"}"))
                .andExpect(jsonPath("$.memo").value(nullValue()));
    }

    @Test
    @DisplayName("다른 날로 옮기면 그 날의 맨 뒤에 붙고, 원래 날의 뒤 장소들은 한 칸씩 당겨진다")
    void moveToAnotherDay() throws Exception {
        long a = addPlace(1, "A");
        addPlace(1, "B");
        addPlace(1, "C");
        addPlace(2, "D");

        as(MEMBER, json(patch(places + "/" + a), "{\"dayNumber\": 2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dayNumber").value(2))
                .andExpect(jsonPath("$.position").value(1));

        assertThat(order(1)).containsExactly("B", "C");
        assertThat(positions(1)).containsExactly(0, 1);
        assertThat(order(2)).containsExactly("D", "A");

        as(MEMBER, json(patch(places + "/" + a), "{\"dayNumber\": 9}")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("지우면 204이고 그 날의 뒤 장소들이 한 칸씩 당겨진다")
    void deletePlace() throws Exception {
        addPlace(1, "A");
        long b = addPlace(1, "B");
        addPlace(1, "C");

        as(MEMBER, delete(places + "/" + b)).andExpect(status().isNoContent());

        assertThat(order(1)).containsExactly("A", "C");
        assertThat(positions(1)).containsExactly(0, 1);
        as(MEMBER, delete(places + "/" + b)).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- 순서 바꾸기

    @Test
    @DisplayName("그 날의 장소 id를 전부 보내면 그 순서로 바뀐다")
    void reorder() throws Exception {
        long a = addPlace(1, "A");
        long b = addPlace(1, "B");
        long c = addPlace(1, "C");

        as(MEMBER, json(put(orderPath(1)), ids(c, a, b))).andExpect(status().isNoContent());

        assertThat(order(1)).containsExactly("C", "A", "B");
        assertThat(positions(1)).containsExactly(0, 1, 2);
    }

    @Test
    @DisplayName("보낸 목록이 지금 그 날의 장소와 다르면 (그사이 누가 더하거나 지움) 409 CONFLICT이고 순서는 그대로다")
    void reorderConflict() throws Exception {
        long a = addPlace(1, "A");
        long b = addPlace(1, "B");
        long c = addPlace(1, "C");
        long d = addPlace(2, "D");

        as(MEMBER, json(put(orderPath(1)), ids(b, a))).andExpect(status().isConflict());
        as(MEMBER, json(put(orderPath(1)), ids(c, b, a, d)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        as(MEMBER, json(put(orderPath(1)), ids(a, a, b))).andExpect(status().isConflict());
        as(MEMBER, json(put(orderPath(1)), ids(c, b, d))).andExpect(status().isConflict());

        assertThat(order(1)).containsExactly("A", "B", "C");
        as(MEMBER, json(put(orderPath(4)), ids())).andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- 도우미

    private void expectField(String body, String field) throws Exception {
        as(MEMBER, json(post(places), body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
    }

    private String orderPath(int day) {
        return "/api/islands/" + islandId + "/trips/" + tripId + "/days/" + day + "/order";
    }

    private static String ids(long... ids) {
        StringBuilder json = new StringBuilder("{\"placeIds\": [");
        for (int i = 0; i < ids.length; i++) {
            json.append(i == 0 ? "" : ", ").append(ids[i]);
        }
        return json.append("]}").toString();
    }

    private static String place(int day, String name, String address, String memo) {
        return "{\"dayNumber\": " + day + ", \"kakaoPlaceId\": \"8259425\", \"name\": \"" + name + "\", \"address\": "
                + quote(address) + ", \"latitude\": 33.394, \"longitude\": 126.239, \"memo\": " + quote(memo) + "}";
    }

    private static String quote(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private long addPlace(int day, String name) throws Exception {
        String response = as(MEMBER, json(post(places), place(day, name, null, null)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private List<String> order(int day) {
        return jdbcTemplate.queryForList(
                "SELECT name FROM trip_places WHERE trip_id = ? AND day_number = ? ORDER BY position",
                String.class,
                tripId,
                day);
    }

    private List<Integer> positions(int day) {
        return jdbcTemplate.queryForList(
                "SELECT position FROM trip_places WHERE trip_id = ? AND day_number = ? ORDER BY position",
                Integer.class,
                tripId,
                day);
    }

    private void insertPlace(int day, int position, String name) {
        jdbcTemplate.update(
                "INSERT INTO trip_places (trip_id, day_number, position, kakao_place_id, name, latitude, longitude,"
                        + " added_by, created_at, updated_at) VALUES (?, ?, ?, '1', ?, 33.39, 126.24, ?, now(), now())",
                tripId,
                day,
                position,
                name,
                MEMBER);
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        var auth = new UsernamePasswordAuthenticationToken(new AuthUser(userId, Role.USER), null, List.of());
        return mockMvc.perform(request.with(authentication(auth)));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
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
