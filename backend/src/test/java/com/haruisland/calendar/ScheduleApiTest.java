package com.haruisland.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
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
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.RateLimitReset;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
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
 * 일정 API를 실제 섬·회원 데이터로 확인한다 (섬 멤버·섬장 확인도 진짜 IslandFacade를 탄다).
 *
 * <p>회원은 @WithAuthUser에 쓸 수 있게 id를 정해서 SQL로 넣는다. 테스트마다 끝나면 되돌린다.
 */
@IntegrationTest
@Transactional
class ScheduleApiTest {

    static final long OWNER = 9001;
    static final long MEMBER = 9002;
    static final long OUTSIDER = 9003;
    static final long LEFT = 9004;

    static final String TIMED = """
            {"title": "회의", "allDay": false, "startAt": "2026-12-03T01:00:00Z", "endAt": "2026-12-03T02:00:00Z"}
            """;
    static final String ALL_DAY = """
            {"title": "생일", "allDay": true, "startDate": "2026-12-05", "endDate": "2026-12-06"}
            """;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    CalendarFacade calendarFacade;

    Long islandId;
    String base;

    @BeforeEach
    void createIsland() {
        // 같은 회원으로 여러 번 만드는 테스트가 모여도 호출 횟수 한도에 걸리지 않게, 지난 테스트의 횟수를 지운다.
        RateLimitReset.clear(redisTemplate, "schedule-create");
        insertUser(OWNER, "섬장");
        insertUser(MEMBER, "섬원");
        insertUser(OUTSIDER, "외부인");
        insertUser(LEFT, "나간사람");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '섬장의 섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                OWNER);
        insertMember(islandId, OWNER, "OWNER");
        insertMember(islandId, MEMBER, "MEMBER");
        base = "/api/islands/" + islandId + "/schedules";
    }

    // ---------------------------------------------------------------- 추가·조회

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("섬원이 시간 일정을 만들면 201과 만든 일정을 돌려주고, 작성자는 고치고 지울 수 있다")
    void createTimed() throws Exception {
        create(TIMED)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("회의"))
                .andExpect(jsonPath("$.allDay").value(false))
                .andExpect(jsonPath("$.startAt").value("2026-12-03T01:00:00Z"))
                .andExpect(jsonPath("$.startDate").value(nullValue()))
                .andExpect(jsonPath("$.authorId").value(MEMBER))
                .andExpect(jsonPath("$.authorName").value("섬원"))
                .andExpect(jsonPath("$.editable").value(true))
                .andExpect(jsonPath("$.deletable").value(true));
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("기간 조회는 시간 일정과 종일 일정을 시작 순으로 items에 담아 준다")
    void listInRange() throws Exception {
        create(ALL_DAY);
        create(TIMED);

        list("2026-12-01", "2026-12-08")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].title").value("회의"))
                .andExpect(jsonPath("$.items[1].title").value("생일"))
                .andExpect(jsonPath("$.items[1].startDate").value("2026-12-05"))
                .andExpect(jsonPath("$.items[1].endDate").value("2026-12-06"));
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("끝은 포함하지 않는다: 기간 끝 날짜에 시작하는 일정과 기간 시작에 끝나는 일정은 빠진다")
    void rangeEndIsExclusive() throws Exception {
        create(ALL_DAY); // 12월 5일 하루

        list("2026-12-06", "2026-12-08").andExpect(jsonPath("$.items", hasSize(0)));
        list("2026-12-01", "2026-12-05").andExpect(jsonPath("$.items", hasSize(0)));
        list("2026-12-05", "2026-12-06").andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("시간 일정은 한국 날짜로 나눈다: UTC 12월 3일 15시 30분은 한국 12월 4일 0시 30분이다")
    void timedScheduleUsesKoreanDate() throws Exception {
        create("""
                {"title": "밤 약속", "allDay": false, "startAt": "2026-12-03T15:30:00Z", "endAt": "2026-12-03T16:00:00Z"}
                """);

        list("2026-12-03", "2026-12-04").andExpect(jsonPath("$.items", hasSize(0)));
        list("2026-12-04", "2026-12-05").andExpect(jsonPath("$.items[0].title").value("밤 약속"));
    }

    // ---------------------------------------------------------------- 권한

    @Test
    @WithAuthUser(userId = OUTSIDER)
    @DisplayName("섬원이 아니면 조회도 추가도 403 NOT_ISLAND_MEMBER")
    void outsiderIsRejected() throws Exception {
        list("2026-12-01", "2026-12-08")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ISLAND_MEMBER"));
        create(TIMED)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ISLAND_MEMBER"));
    }

    @Test
    @DisplayName("섬장은 남의 일정을 고칠 수 없지만 지울 수는 있다")
    void ownerCanDeleteButNotEdit() throws Exception {
        long scheduleId = insertSchedule(MEMBER);

        as(
                        OWNER,
                        patch(base + "/" + scheduleId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ALL_DAY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_FORBIDDEN"));
        as(OWNER, listRequest())
                .andExpect(jsonPath("$.items[0].editable").value(false))
                .andExpect(jsonPath("$.items[0].deletable").value(true));

        as(OWNER, delete(base + "/" + scheduleId)).andExpect(status().isNoContent());
        assertThat(countSchedules()).isZero();
    }

    @Test
    @DisplayName("섬원은 남의 일정을 고치지도 지우지도 못한다")
    void memberCannotTouchOthersSchedule() throws Exception {
        long scheduleId = insertSchedule(OWNER);

        as(
                        MEMBER,
                        patch(base + "/" + scheduleId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ALL_DAY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_FORBIDDEN"));
        as(MEMBER, delete(base + "/" + scheduleId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_FORBIDDEN"));
        as(MEMBER, listRequest())
                .andExpect(jsonPath("$.items[0].editable").value(false))
                .andExpect(jsonPath("$.items[0].deletable").value(false));
        assertThat(countSchedules()).isOne();
    }

    @Test
    @DisplayName("섬을 나간 사람의 일정은 남고 '나간 섬원'으로 보이며, 섬장만 지울 수 있다")
    void leftMembersScheduleStays() throws Exception {
        long scheduleId = insertSchedule(LEFT); // 섬원일 때 썼고, 지금은 island_members에 없다

        as(OWNER, listRequest())
                .andExpect(jsonPath("$.items[0].authorName").value(ScheduleService.LEFT_MEMBER_NAME))
                .andExpect(jsonPath("$.items[0].editable").value(false))
                .andExpect(jsonPath("$.items[0].deletable").value(true));
        as(LEFT, delete(base + "/" + scheduleId)).andExpect(status().isForbidden());
        as(OWNER, delete(base + "/" + scheduleId)).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("작성자가 탈퇴했으면 '탈퇴한 사용자'로 보인다")
    void withdrawnAuthorName() throws Exception {
        insertSchedule(LEFT);
        jdbcTemplate.update(
                "UPDATE users SET nickname = NULL, status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", LEFT);

        as(OWNER, listRequest()).andExpect(jsonPath("$.items[0].authorName").value("탈퇴한 사용자"));
    }

    // ---------------------------------------------------------------- 수정

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("작성자가 시간 일정을 종일 일정으로 바꾸면 시각은 비고 날짜만 남는다")
    void updateTimedToAllDay() throws Exception {
        long scheduleId = idOf(create(TIMED));

        mockMvc.perform(patch(base + "/" + scheduleId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ALL_DAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("생일"))
                .andExpect(jsonPath("$.allDay").value(true))
                .andExpect(jsonPath("$.startAt").value(nullValue()))
                .andExpect(jsonPath("$.startDate").value("2026-12-05"));
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("다른 섬 경로로 이 섬의 일정을 건드리거나 없는 번호를 쓰면 404")
    void otherIslandsScheduleIsNotFound() throws Exception {
        long scheduleId = idOf(create(TIMED));
        insertUser(9005, "다른섬장");
        Long otherIsland = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (9005, '다른 섬', now(), now())"
                        + " RETURNING id",
                Long.class);
        // 나를 다른 섬의 섬원으로 옮긴다. 그 섬 경로로 원래 섬의 일정 번호를 보내도 찾을 수 없어야 한다.
        jdbcTemplate.update(
                "UPDATE island_members SET island_id = ? WHERE user_id = ? AND island_id = ?",
                otherIsland,
                MEMBER,
                islandId);

        mockMvc.perform(delete("/api/islands/" + otherIsland + "/schedules/" + scheduleId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(delete("/api/islands/" + otherIsland + "/schedules/999999"))
                .andExpect(status().isNotFound());
        assertThat(countSchedules()).isOne();
    }

    // ---------------------------------------------------------------- 입력값

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("제목이 비었거나 50자를 넘으면 400이고 어느 입력칸인지 한국어 문구와 함께 알려 준다")
    void rejectsInvalidTitle() throws Exception {
        create("""
                        {"title": " ", "allDay": true, "startDate": "2026-12-05", "endDate": "2026-12-06"}
                        """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("일정 제목을 입력해 주세요"));
        create("""
                        {"title": "회의", "startDate": "2026-12-05", "endDate": "2026-12-06"}
                        """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("allDay"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("하루 종일 여부를 골라 주세요"));
        create("{\"title\": \"" + "가".repeat(51)
                        + "\", \"allDay\": true, \"startDate\": \"2026-12-05\", \"endDate\": \"2026-12-06\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        // 전각 공백(U+3000)만 든 제목도 비어 있는 제목이다. @NotBlank(trim 기준)는 통과시켜 저장할 때 409가 났다.
        create("{\"title\": \"\u3000\", \"allDay\": true, \"startDate\": \"2026-12-05\", \"endDate\": \"2026-12-06\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("일정 제목을 입력해 주세요"));
        assertThat(countSchedules()).isZero();
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("제목에 줄바꿈(\\n, \\r, U+0085, U+2028, U+2029)이 있으면 400이고 필드는 title")
    void rejectsTitleWithLineBreak() throws Exception {
        for (String lineBreak : new String[] {"\\n", "\\r", "\\u0085", "\\u2028", "\\u2029"}) {
            create("{\"title\": \"점심" + lineBreak
                            + "회의\", \"allDay\": true, \"startDate\": \"2026-12-05\", \"endDate\": \"2026-12-06\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("title"))
                    .andExpect(jsonPath("$.fieldErrors[0].message").value("일정 제목은 줄바꿈 없이 50자 이하여야 합니다"));
        }
        assertThat(countSchedules()).isZero();
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("제목 길이는 앞뒤 공백을 뺀 글자 수로 센다: 공백 포함 54자, 이모지 50개도 50자라 저장된다")
    void countsTitleLengthAfterStrip() throws Exception {
        String fifty = "가".repeat(50);
        create("{\"title\": \"  " + fifty
                        + "  \", \"allDay\": true, \"startDate\": \"2026-12-05\", \"endDate\": \"2026-12-06\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value(fifty));
        // 이모지는 UTF-16으로 2칸이지만 DB(char_length)와 AI 초안처럼 한 글자로 센다.
        String emojis = "🎂".repeat(50);
        create("{\"title\": \"" + emojis
                        + "\", \"allDay\": true, \"startDate\": \"2026-12-05\", \"endDate\": \"2026-12-06\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value(emojis));
        create("{\"title\": \"" + "🎂".repeat(51)
                        + "\", \"allDay\": true, \"startDate\": \"2026-12-05\", \"endDate\": \"2026-12-06\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        assertThat(countSchedules()).isEqualTo(2);
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("종일 여부와 맞지 않는 시각·날짜, 시작보다 이르거나 같은 끝, 시간대 없는 시각은 400")
    void rejectsInvalidPeriod() throws Exception {
        for (String body : List.of(
                // 종일인데 시각을 보냄
                "{\"title\": \"t\", \"allDay\": true, \"startAt\": \"2026-12-03T01:00:00Z\","
                        + " \"endAt\": \"2026-12-03T02:00:00Z\"}",
                // 시간 일정인데 날짜를 보냄
                "{\"title\": \"t\", \"allDay\": false, \"startDate\": \"2026-12-05\", \"endDate\": \"2026-12-06\"}",
                // 끝이 시작과 같음 (끝은 포함하지 않으므로 하루 종일은 다음 날로 끝남)
                "{\"title\": \"t\", \"allDay\": true, \"startDate\": \"2026-12-05\", \"endDate\": \"2026-12-05\"}",
                // 끝이 시작보다 이름
                "{\"title\": \"t\", \"allDay\": false, \"startAt\": \"2026-12-03T02:00:00Z\","
                        + " \"endAt\": \"2026-12-03T01:00:00Z\"}",
                // 시간대가 없는 시각
                "{\"title\": \"t\", \"allDay\": false, \"startAt\": \"2026-12-03T10:00:00\","
                        + " \"endAt\": \"2026-12-03T11:00:00\"}",
                // 종일 여부가 없음
                "{\"title\": \"t\", \"startDate\": \"2026-12-05\", \"endDate\": \"2026-12-06\"}")) {
            create(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        assertThat(countSchedules()).isZero();
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("조회 기간은 to가 from보다 늦고 최대 62일이다")
    void rejectsInvalidRange() throws Exception {
        list("2026-12-05", "2026-12-05").andExpect(status().isBadRequest());
        list("2026-12-06", "2026-12-05").andExpect(status().isBadRequest());
        list("2026-12-01", "2027-02-02").andExpect(status().isBadRequest()); // 63일
        list("2026-12-01", "2027-02-01").andExpect(status().isOk()); // 62일
        mockMvc.perform(get(base).param("from", "2026-12-01")).andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- 다른 기능에 공개

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("CalendarFacade.findSchedules는 조회 API와 같은 일정을 시작 순으로 준다")
    void facadeReturnsSummaries() throws Exception {
        create(ALL_DAY);
        create(TIMED);

        List<ScheduleSummary> found =
                calendarFacade.findSchedules(islandId, LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-08"));

        assertThat(found).extracting(ScheduleSummary::title).containsExactly("회의", "생일");
        assertThat(found.get(1).startDate()).isEqualTo(LocalDate.parse("2026-12-05"));
    }

    // ---------------------------------------------------------------- 도우미

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(
                post(base).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions list(String from, String to) throws Exception {
        return mockMvc.perform(get(base).param("from", from).param("to", to));
    }

    private MockHttpServletRequestBuilder listRequest() {
        return get(base).param("from", "2026-12-01").param("to", "2026-12-08");
    }

    /** 한 테스트 안에서 로그인한 사람을 바꿔 가며 요청한다 (@WithAuthUser는 테스트 하나에 한 사람). */
    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        var auth = new UsernamePasswordAuthenticationToken(new AuthUser(userId, Role.USER), null, List.of());
        return mockMvc.perform(request.with(authentication(auth)));
    }

    private static long idOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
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

    /** 12월 5일 하루 종일 일정을 SQL로 직접 넣는다 (나간 섬원의 일정처럼 API로 만들 수 없는 경우). */
    private long insertSchedule(long authorId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO schedules (island_id, author_id, title, all_day, start_date, end_date, created_at,"
                        + " updated_at) VALUES (?, ?, '일정', true, '2026-12-05', '2026-12-06', now(), now()) RETURNING id",
                Long.class,
                islandId,
                authorId);
    }

    private int countSchedules() {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM schedules WHERE island_id = ?", Integer.class, islandId);
    }
}
