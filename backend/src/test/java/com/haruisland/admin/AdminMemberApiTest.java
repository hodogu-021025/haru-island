package com.haruisland.admin;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.Role;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.island.IslandFacade;
import com.haruisland.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 관리자 회원 검색·상세 API (specs/admin.md "계정 관리"). */
@IntegrationTest
class AdminMemberApiTest {

    private static final long ADMIN_ID = 9901;
    private static final long KIM_ID = 9902;
    private static final long LEE_ID = 9903;
    private static final long SUSPENDED_ID = 9904;
    private static final long WITHDRAWN_ID = 9905;

    private static final Instant SUSPENDED_UNTIL = Instant.parse("2027-01-01T00:00:00Z");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoBean
    IslandFacade islandFacade;

    @BeforeEach
    void setUp() {
        when(islandFacade.countIslandsOf(SUSPENDED_ID)).thenReturn(2L);
        insertUser(ADMIN_ID, "회원검색관리자", "ADMIN", "ACTIVE", null);
        insertUser(KIM_ID, "SrchKim", "USER", "ACTIVE", null);
        insertUser(LEE_ID, "Srch이영희", "USER", "ACTIVE", null);
        insertUser(SUSPENDED_ID, "Srch정지", "USER", "SUSPENDED", SUSPENDED_UNTIL);
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, withdrawn_at, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, NULL, 'USER', 'WITHDRAWN', now(), now(), now())"
                        + " ON CONFLICT (id) DO NOTHING",
                WITHDRAWN_ID);
    }

    @AfterEach
    void cleanUp() {
        // 이 테스트는 실제로 커밋하므로, 넣은 경고·신고·회원을 직접 지운다.
        jdbcTemplate.update("DELETE FROM warnings WHERE user_id IN (?, ?)", SUSPENDED_ID, KIM_ID);
        jdbcTemplate.update("DELETE FROM reports WHERE reporter_id IN (?, ?)", KIM_ID, LEE_ID);
        jdbcTemplate.update(
                "DELETE FROM users WHERE id IN (?, ?, ?, ?, ?)", ADMIN_ID, KIM_ID, LEE_ID, SUSPENDED_ID, WITHDRAWN_ID);
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("닉네임 일부로 대소문자 없이 찾고, 최근 가입한 회원부터 보여 준다")
    void searchesByNickname() throws Exception {
        mockMvc.perform(get("/api/admin/members").param("query", " srch "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].id").value(SUSPENDED_ID))
                .andExpect(jsonPath("$.items[0].status").value("SUSPENDED"))
                .andExpect(jsonPath("$.items[0].suspendedUntil").value("2027-01-01T00:00:00Z"))
                .andExpect(jsonPath("$.items[1].nickname").value("Srch이영희"))
                .andExpect(jsonPath("$.items[2].nickname").value("SrchKim"))
                .andExpect(jsonPath("$.items[2].role").value("USER"))
                .andExpect(jsonPath("$.items[2].createdAt").exists());
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("숫자만 넣으면 회원 번호로도 찾는다. 탈퇴 회원은 \"탈퇴한 사용자\"로 보인다")
    void searchesById() throws Exception {
        mockMvc.perform(get("/api/admin/members").param("query", String.valueOf(WITHDRAWN_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(WITHDRAWN_ID))
                .andExpect(jsonPath("$.items[0].nickname").value("탈퇴한 사용자"))
                .andExpect(jsonPath("$.items[0].status").value("WITHDRAWN"));
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("상태로 거르고, before·size로 쪽을 넘긴다. LIKE 특수 문자는 글자 그대로 찾는다")
    void filtersAndPages() throws Exception {
        mockMvc.perform(get("/api/admin/members").param("query", "srch").param("status", "ACTIVE"))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(LEE_ID));

        mockMvc.perform(get("/api/admin/members").param("query", "srch").param("size", "2"))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[1].id").value(LEE_ID));
        mockMvc.perform(get("/api/admin/members")
                        .param("query", "srch")
                        .param("size", "2")
                        .param("before", String.valueOf(LEE_ID)))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(KIM_ID));

        mockMvc.perform(get("/api/admin/members").param("query", "%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("상세는 상태·정지 기한·가입 시각, 속한 섬 수(IslandFacade), 받은 경고 수(확인 여부와 상관없이 전부)를 준다. 없는 회원은 404")
    void detail() throws Exception {
        insertWarning(KIM_ID, SUSPENDED_ID, null);
        insertWarning(LEE_ID, SUSPENDED_ID, Instant.parse("2026-12-01T00:00:00Z")); // 확인한 경고도 센다
        insertWarning(LEE_ID, KIM_ID, null); // 다른 회원의 경고는 세지 않는다

        mockMvc.perform(get("/api/admin/members/{id}", SUSPENDED_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("Srch정지"))
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.suspendedUntil").value("2027-01-01T00:00:00Z"))
                .andExpect(jsonPath("$.withdrawnAt").doesNotExist())
                .andExpect(jsonPath("$.warningCount").value(2))
                .andExpect(jsonPath("$.islandCount").value(2));

        mockMvc.perform(get("/api/admin/members/{id}", WITHDRAWN_ID))
                .andExpect(jsonPath("$.nickname").value("탈퇴한 사용자"))
                .andExpect(jsonPath("$.withdrawnAt").exists())
                .andExpect(jsonPath("$.warningCount").value(0))
                .andExpect(jsonPath("$.islandCount").value(0));

        mockMvc.perform(get("/api/admin/members/{id}", 999_999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("검색어가 30자를 넘거나 size가 범위 밖이거나 상태가 틀리면 400")
    void rejectsInvalidParams() throws Exception {
        mockMvc.perform(get("/api/admin/members").param("query", "가".repeat(31)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/members").param("size", "101")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/members").param("status", "SLEEPING")).andExpect(status().isBadRequest());
    }

    @Test
    @WithAuthUser(userId = KIM_ID)
    @DisplayName("관리자가 아니면 403")
    void forbidsNonAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/members")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/members/{id}", KIM_ID)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("로그인하지 않으면 401")
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/admin/members")).andExpect(status().isUnauthorized());
    }

    /** 신고를 처리해 남긴 경고. 경고는 처리된(WARNED) 신고 하나에 하나씩 붙는다. */
    private void insertWarning(long reporterId, long userId, Instant confirmedAt) {
        Long reportId = jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status, resolved_by, resolved_at,"
                        + " created_at, updated_at) VALUES (?, 'USER', ?, 'ABUSE', 'WARNED', ?, now(), now(), now())"
                        + " RETURNING id",
                Long.class,
                reporterId,
                userId,
                ADMIN_ID);
        jdbcTemplate.update(
                "INSERT INTO warnings (user_id, report_id, reason, confirmed_at, created_at, updated_at)"
                        + " VALUES (?, ?, '욕설', ?, now(), now())",
                userId,
                reportId,
                confirmedAt == null ? null : Timestamp.from(confirmedAt));
    }

    private void insertUser(long id, String nickname, String role, String status, Instant suspendedUntil) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, suspended_until, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, ?, ?, ?, ?, now(), now())"
                        + " ON CONFLICT (id) DO NOTHING",
                id,
                nickname,
                role,
                status,
                suspendedUntil == null ? null : Timestamp.from(suspendedUntil));
    }
}
