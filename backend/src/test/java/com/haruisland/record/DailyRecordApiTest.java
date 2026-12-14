package com.haruisland.record;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * 하루 기록 API. 시계는 한국 시간 2026-12-05 00:30(UTC로는 아직 12월 4일)에 고정해, "오늘"을 한국 날짜로 판단하는지 본다.
 *
 * <p>회원은 @WithAuthUser에 쓸 수 있게 id를 정해서 SQL로 넣는다. 테스트마다 끝나면 되돌린다.
 */
@IntegrationTest
@Transactional
class DailyRecordApiTest {

    static final long ME = 9801;
    static final long OTHER = 9802;
    static final String BASE = "/api/me/daily-records";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    MutableClock clock;

    @BeforeEach
    void setUp() {
        clock.fixAt(Instant.parse("2026-12-04T15:30:00Z"));
        insertUser(ME, "기록주인");
        insertUser(OTHER, "다른회원");
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    // ---------------------------------------------------------------- 쓰기·덮어쓰기

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("처음 쓰면 200과 저장한 기록을 돌려주고, 한 줄은 앞뒤 공백을 빼고 저장한다")
    void write() throws Exception {
        write("2026-12-03", "{\"mood\": \"GOOD\", \"content\": \"  산책했다 🌿  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-12-03"))
                .andExpect(jsonPath("$.mood").value("GOOD"))
                .andExpect(jsonPath("$.content").value("산책했다 🌿"));

        list("2026-12-01", "2026-12-08")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].content").value("산책했다 🌿"));
    }

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("같은 날짜로 다시 쓰면 덮어쓰고 행은 하나로 남는다")
    void rewrite() throws Exception {
        write("2026-12-03", "{\"mood\": \"GOOD\", \"content\": \"처음\"}").andExpect(status().isOk());
        write("2026-12-03", "{\"mood\": \"SAD\", \"content\": \"다시\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mood").value("SAD"))
                .andExpect(jsonPath("$.content").value("다시"));

        assertThat(countRecords(ME)).isEqualTo(1);
    }

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("한 줄은 없어도 되고, 공백뿐이면 비운다 (기분만 남기기)")
    void moodOnly() throws Exception {
        write("2026-12-02", "{\"mood\": \"TIRED\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value(nullValue()));
        write("2026-12-03", "{\"mood\": \"OKAY\", \"content\": \"   \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value(nullValue()));
    }

    // ---------------------------------------------------------------- 날짜

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("한국 날짜로 오늘(UTC로는 아직 어제)은 쓸 수 있고, 내일은 400 INVALID_INPUT")
    void todayInSeoul() throws Exception {
        write("2026-12-05", "{\"mood\": \"GREAT\"}").andExpect(status().isOk());

        write("2026-12-06", "{\"mood\": \"GREAT\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        assertThat(countRecords(ME)).isEqualTo(1);
    }

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("날짜 모양이 아니면 400 INVALID_INPUT")
    void badDate() throws Exception {
        write("12-03", "{\"mood\": \"GOOD\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    // ---------------------------------------------------------------- 입력값

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("한 줄은 앞뒤 공백을 뺀 100자까지 (이모지도 한 글자), 넘으면 400이고 필드는 content")
    void contentLength() throws Exception {
        write("2026-12-03", body("GOOD", " " + "🌿".repeat(100) + " ")).andExpect(status().isOk());

        write("2026-12-03", body("GOOD", "🌿".repeat(101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("content"));
    }

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("한 줄에 줄바꿈(\\n, \\r, U+0085, U+2028, U+2029)이 있으면 400이고 필드는 content")
    void contentNewline() throws Exception {
        for (String lineBreak : new String[] {"\\n", "\\r", "\\u0085", "\\u2028", "\\u2029"}) {
            write("2026-12-03", "{\"mood\": \"GOOD\", \"content\": \"첫 줄" + lineBreak + "둘째 줄\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("content"));
        }
        assertThat(countRecords(ME)).isZero();
    }

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("기분이 없으면 400이고 필드는 mood, 정해 둔 값이 아니면 400 INVALID_INPUT")
    void mood() throws Exception {
        write("2026-12-03", "{\"content\": \"기분 없음\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("mood"));

        write("2026-12-03", "{\"mood\": \"HUNGRY\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        assertThat(countRecords(ME)).isZero();
    }

    // ---------------------------------------------------------------- 조회

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("기간 안([from, to))의 내 기록만 날짜 순으로 주고, 남의 기록은 섞이지 않는다")
    void listOnlyMineInRange() throws Exception {
        insertRecord(OTHER, "2026-12-02", "남의 기록");
        write("2026-12-03", "{\"mood\": \"SAD\"}").andExpect(status().isOk());
        write("2026-12-01", "{\"mood\": \"GOOD\"}").andExpect(status().isOk());
        write("2026-11-30", "{\"mood\": \"OKAY\"}").andExpect(status().isOk());

        list("2026-12-01", "2026-12-03")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].date").value("2026-12-01"));
        list("2026-11-01", "2026-12-08")
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].date").value("2026-11-30"))
                .andExpect(jsonPath("$.items[2].date").value("2026-12-03"));
    }

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("조회 기간은 to가 from보다 늦고 62일 이하여야 한다")
    void listRange() throws Exception {
        list("2026-12-01", "2026-12-01").andExpect(status().isBadRequest());
        list("2026-10-01", "2026-12-02").andExpect(status().isOk()); // 62일
        list("2026-10-01", "2026-12-03")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    // ---------------------------------------------------------------- 지우기

    @Test
    @WithAuthUser(userId = ME)
    @DisplayName("지우면 204이고, 없는 날짜를 지워도 204. 같은 날짜의 남의 기록은 남는다")
    void deleteOwn() throws Exception {
        insertRecord(OTHER, "2026-12-03", "남의 기록");
        write("2026-12-03", "{\"mood\": \"GOOD\"}").andExpect(status().isOk());

        mockMvc.perform(delete(BASE + "/2026-12-03")).andExpect(status().isNoContent());
        mockMvc.perform(delete(BASE + "/2026-12-03")).andExpect(status().isNoContent());

        assertThat(countRecords(ME)).isZero();
        assertThat(countRecords(OTHER)).isEqualTo(1);
    }

    @Test
    @DisplayName("로그인하지 않으면 401")
    void unauthenticated() throws Exception {
        list("2026-12-01", "2026-12-08").andExpect(status().isUnauthorized());
        write("2026-12-03", "{\"mood\": \"GOOD\"}").andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- 도우미

    private ResultActions write(String date, String json) throws Exception {
        return mockMvc.perform(
                put(BASE + "/" + date).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions list(String from, String to) throws Exception {
        return mockMvc.perform(get(BASE).param("from", from).param("to", to));
    }

    private static String body(String mood, String content) {
        return "{\"mood\": \"" + mood + "\", \"content\": \"" + content + "\"}";
    }

    private int countRecords(long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM daily_records WHERE user_id = ?", Integer.class, userId);
    }

    private void insertRecord(long userId, String date, String content) {
        jdbcTemplate.update(
                "INSERT INTO daily_records (user_id, record_date, mood, content, created_at, updated_at)"
                        + " VALUES (?, ?::date, 'GOOD', ?, now(), now())",
                userId,
                date,
                content);
    }

    private void insertUser(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
    }
}
