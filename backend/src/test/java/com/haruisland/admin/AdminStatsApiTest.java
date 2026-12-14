package com.haruisland.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.ai.AiFacade;
import com.haruisland.ai.AiTodayUsage;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 관리자 대시보드 통계 API (specs/admin.md "대시보드"). */
@IntegrationTest
class AdminStatsApiTest {

    /** 한국 시각 2027-03-10 09:00. 오늘 0시 = UTC 03-09 15:00. 다른 테스트가 넣은 회원과 날짜가 겹치지 않게 먼 날로 둔다. */
    private static final Instant NOW = Instant.parse("2027-03-10T00:00:00Z");

    private static final long ADMIN_ID = 9501;
    private static final long TODAY_ID = 9502;
    private static final long YESTERDAY_ID = 9503;
    private static final long WITHDRAWN_ID = 9504;
    private static final long MEMBER_ID = 9505;

    /** NOW의 한국 날짜로 센 오늘 접속자 키. 섬 입장으로 세는 것은 world 테스트가 보고, 여기서는 비워 두고 0이 오는지만 본다. */
    private static final String VISITORS_KEY = "dau:20270310";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    MutableClock clock;

    @Autowired
    StringRedisTemplate redisTemplate;

    @MockitoBean
    AiFacade aiFacade;

    @BeforeEach
    void setUp() {
        clock.fixAt(NOW);
        redisTemplate.delete(VISITORS_KEY);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?)", TODAY_ID, YESTERDAY_ID, WITHDRAWN_ID);
        insertUser(ADMIN_ID, "통계관리자", "ADMIN", Instant.parse("2026-12-01T00:00:00Z"));
        insertUser(MEMBER_ID, "통계주민", "USER", Instant.parse("2026-12-01T00:00:00Z"));
        when(aiFacade.todayUsage()).thenReturn(new AiTodayUsage(12, 10, 200, 5.0));
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        redisTemplate.delete(VISITORS_KEY);
        // 이 테스트는 실제로 커밋하므로, 넣은 신고·섬·문의·회원을 직접 지운다.
        jdbcTemplate.update("DELETE FROM reports WHERE reporter_id IN (?, ?)", TODAY_ID, MEMBER_ID);
        jdbcTemplate.update("DELETE FROM inquiries WHERE user_id IN (?, ?)", TODAY_ID, MEMBER_ID);
        jdbcTemplate.update("DELETE FROM island_members WHERE user_id IN (?, ?)", TODAY_ID, MEMBER_ID);
        jdbcTemplate.update("DELETE FROM islands WHERE owner_id IN (?, ?)", TODAY_ID, MEMBER_ID);
        jdbcTemplate.update(
                "DELETE FROM users WHERE id IN (?, ?, ?, ?, ?)",
                ADMIN_ID,
                TODAY_ID,
                YESTERDAY_ID,
                WITHDRAWN_ID,
                MEMBER_ID);
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("가입자 수와 오늘(한국 날짜) 가입자, 섬 수, 처리 전 신고 수, 답변을 기다리는 문의 수를 세고, 탈퇴 회원은 빼며, 오늘 AI 사용량을 붙인다")
    void countsMembersAndAiUsage() throws Exception {
        String before = mockMvc.perform(get("/api/admin/stats"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        insertUser(TODAY_ID, "통계오늘", "USER", Instant.parse("2027-03-09T15:00:00Z")); // 한국 03-10 00:00
        insertUser(YESTERDAY_ID, "통계어제", "USER", Instant.parse("2027-03-09T14:59:59Z")); // 한국 03-09 23:59:59
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, withdrawn_at, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, NULL, 'USER', 'WITHDRAWN', ?, ?, ?)",
                WITHDRAWN_ID,
                Timestamp.from(NOW),
                Timestamp.from(NOW),
                Timestamp.from(NOW));
        insertIsland(TODAY_ID);
        insertIsland(MEMBER_ID);
        insertInquiry(MEMBER_ID, "OPEN");
        insertInquiry(TODAY_ID, "OPEN");
        insertInquiry(MEMBER_ID, "ANSWERED"); // 답변한 문의와 닫은 문의는 세지 않는다
        insertInquiry(MEMBER_ID, "CLOSED");
        insertReport(MEMBER_ID, TODAY_ID, "OPEN");
        insertReport(TODAY_ID, MEMBER_ID, "OPEN");
        insertReport(MEMBER_ID, YESTERDAY_ID, "DISMISSED"); // 처리한 신고는 세지 않는다

        String after = mockMvc.perform(get("/api/admin/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.todayVisitors").value(0))
                .andExpect(jsonPath("$.ai.calls").value(12))
                .andExpect(jsonPath("$.ai.providerRequests").value(10))
                .andExpect(jsonPath("$.ai.dailyLimit").value(200))
                .andExpect(jsonPath("$.ai.usagePercent").value(5.0))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(number(after, "$.members") - number(before, "$.members")).isEqualTo(2);
        assertThat(number(after, "$.todaySignups") - number(before, "$.todaySignups"))
                .isEqualTo(1);
        assertThat(number(after, "$.islands") - number(before, "$.islands")).isEqualTo(2);
        assertThat(number(after, "$.openReports") - number(before, "$.openReports"))
                .isEqualTo(2);
        assertThat(number(after, "$.openInquiries") - number(before, "$.openInquiries"))
                .isEqualTo(2);
    }

    @Test
    @WithAuthUser(userId = MEMBER_ID)
    @DisplayName("관리자가 아니면 403")
    void forbidsNonAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/stats")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("로그인하지 않으면 401")
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/admin/stats")).andExpect(status().isUnauthorized());
    }

    private static long number(String json, String path) {
        return JsonPath.<Number>read(json, path).longValue();
    }

    private void insertIsland(long ownerId) {
        Long islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '통계의 섬', now(), now()) RETURNING id",
                Long.class,
                ownerId);
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at)"
                        + " VALUES (?, ?, 'OWNER', now(), now())",
                islandId,
                ownerId);
    }

    /** 회원 신고. OPEN이 아니면 처리한 관리자·시각이 함께 있어야 한다 (DB CHECK). */
    private void insertReport(long reporterId, long targetUserId, String status) {
        boolean resolved = !status.equals("OPEN");
        jdbcTemplate.update(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status, resolved_by, resolved_at,"
                        + " created_at, updated_at) VALUES (?, 'USER', ?, 'ABUSE', ?, ?, ?, now(), now())",
                reporterId,
                targetUserId,
                status,
                resolved ? ADMIN_ID : null,
                resolved ? Timestamp.from(NOW) : null);
    }

    /** ANSWERED는 답변·답변 관리자·답변 시각이 함께 있어야 한다 (DB CHECK). CLOSED는 답변 없이 닫은 문의로 넣는다. */
    private void insertInquiry(long userId, String status) {
        boolean answered = status.equals("ANSWERED");
        jdbcTemplate.update(
                "INSERT INTO inquiries (user_id, category, title, content, status, answer, answered_by, answered_at,"
                        + " created_at, updated_at) VALUES (?, 'ETC', '통계 문의', '내용', ?, ?, ?, ?, now(), now())",
                userId,
                status,
                answered ? "답변" : null,
                answered ? ADMIN_ID : null,
                answered ? Timestamp.from(NOW) : null);
    }

    private void insertUser(long id, String nickname, String role, Instant createdAt) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, ?, ?, 'ACTIVE', ?, ?)"
                        + " ON CONFLICT (id) DO NOTHING",
                id,
                nickname,
                role,
                Timestamp.from(createdAt),
                Timestamp.from(createdAt));
    }
}
