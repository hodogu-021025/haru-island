package com.haruisland.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/** 조치 이력 남기기(AdminFacade)와 조회 API (specs/admin.md "조치 이력"). */
@IntegrationTest
class AdminActionApiTest {

    private static final long ADMIN_ID = 9201;
    private static final long OTHER_ADMIN_ID = 9202;
    private static final long MEMBER_ID = 9203;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    AdminFacade adminFacade;

    @Autowired
    TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM admin_actions");
        insertUser(ADMIN_ID, "관리자하나", "ADMIN");
        insertUser(OTHER_ADMIN_ID, "관리자둘", "ADMIN");
        insertUser(MEMBER_ID, "섬주민", "USER");
    }

    @AfterEach
    void cleanUp() {
        // 이 테스트는 실제로 커밋하므로 넣은 행을 직접 지운다.
        jdbcTemplate.update("DELETE FROM admin_actions");
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?)", ADMIN_ID, OTHER_ADMIN_ID, MEMBER_ID);
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("남긴 조치를 최근 것부터 보여 주고, 관리자와 대상 회원의 닉네임을 붙인다. 사유는 다듬고 비었으면 null")
    void listsRecordedActions() throws Exception {
        record(ADMIN_ID, AdminActionType.SUSPEND, AdminTargetType.USER, MEMBER_ID, "  욕설 반복  ");
        record(OTHER_ADMIN_ID, AdminActionType.NOTICE_CREATE, AdminTargetType.NOTICE, 5L, " ");

        mockMvc.perform(get("/api/admin/actions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.items[0].actionType").value("NOTICE_CREATE"))
                .andExpect(jsonPath("$.items[0].adminName").value("관리자둘"))
                .andExpect(jsonPath("$.items[0].targetName").doesNotExist())
                .andExpect(jsonPath("$.items[0].reason").doesNotExist())
                .andExpect(jsonPath("$.items[1].actionType").value("SUSPEND"))
                .andExpect(jsonPath("$.items[1].adminName").value("관리자하나"))
                .andExpect(jsonPath("$.items[1].targetType").value("USER"))
                .andExpect(jsonPath("$.items[1].targetId").value(MEMBER_ID))
                .andExpect(jsonPath("$.items[1].targetName").value("섬주민"))
                .andExpect(jsonPath("$.items[1].reason").value("욕설 반복"));
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("관리자·종류·대상 회원·한국 날짜로 거르고, before·size로 쪽을 넘긴다")
    void filtersAndPages() throws Exception {
        record(ADMIN_ID, AdminActionType.SUSPEND, AdminTargetType.USER, MEMBER_ID, "1");
        record(ADMIN_ID, AdminActionType.UNSUSPEND, AdminTargetType.USER, MEMBER_ID, "2");
        record(OTHER_ADMIN_ID, AdminActionType.SUSPEND, AdminTargetType.USER, OTHER_ADMIN_ID, "3");
        // 한국 날짜 12월 5일 00:30에 남긴 조치 (UTC로는 12월 4일)
        jdbcTemplate.update(
                "UPDATE admin_actions SET created_at = ? WHERE reason = '1'",
                Timestamp.from(Instant.parse("2026-12-04T15:30:00Z")));

        mockMvc.perform(get("/api/admin/actions").param("adminId", String.valueOf(ADMIN_ID)))
                .andExpect(jsonPath("$.items.length()").value(2));
        mockMvc.perform(get("/api/admin/actions").param("type", "SUSPEND"))
                .andExpect(jsonPath("$.items.length()").value(2));
        mockMvc.perform(get("/api/admin/actions").param("targetUserId", String.valueOf(MEMBER_ID)))
                .andExpect(jsonPath("$.items.length()").value(2));
        mockMvc.perform(get("/api/admin/actions").param("from", "2026-12-05").param("to", "2026-12-06"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].reason").value("1"));

        String first = mockMvc.perform(get("/api/admin/actions").param("size", "2"))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        Long lastId = com.jayway.jsonpath.JsonPath.<Number>read(first, "$.items[1].id")
                .longValue();
        mockMvc.perform(get("/api/admin/actions").param("size", "2").param("before", String.valueOf(lastId)))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].reason").value("1"))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("사유가 500글자를 넘으면 잘라서 남긴다")
    void truncatesLongReason() {
        record(ADMIN_ID, AdminActionType.WARN, AdminTargetType.USER, MEMBER_ID, "가".repeat(600));

        assertThat(jdbcTemplate.queryForObject("SELECT char_length(reason) FROM admin_actions", Integer.class))
                .isEqualTo(500);
    }

    @Test
    @DisplayName("트랜잭션 밖에서 부르면 혼자 커밋하지 않고 예외가 난다. 조치가 롤백되면 이력도 남지 않는다")
    void requiresCallerTransaction() {
        assertThatThrownBy(() -> adminFacade.recordAction(
                        ADMIN_ID, AdminActionType.WARN, AdminTargetType.USER, MEMBER_ID, "트랜잭션 없음"))
                .isInstanceOf(IllegalTransactionStateException.class);

        transactionTemplate.executeWithoutResult(status -> {
            adminFacade.recordAction(ADMIN_ID, AdminActionType.WARN, AdminTargetType.USER, MEMBER_ID, "롤백됨");
            status.setRollbackOnly();
        });

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM admin_actions", Integer.class))
                .isZero();
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("size가 범위를 벗어나거나, 종류 이름이 틀리거나, 끝 날짜가 시작 날짜보다 늦지 않으면 400")
    void rejectsInvalidParams() throws Exception {
        mockMvc.perform(get("/api/admin/actions").param("size", "101")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/actions").param("type", "DELETE_ALL")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/actions").param("from", "2026-12-07").param("to", "2026-12-06"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/admin/actions").param("from", "2026-12-07").param("to", "2026-12-07"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithAuthUser(userId = MEMBER_ID)
    @DisplayName("일반 회원은 403")
    void forbidsNonAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/actions")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("로그인하지 않으면 401")
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/admin/actions")).andExpect(status().isUnauthorized());
    }

    private void insertUser(long id, String nickname, String role) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, ?, ?, 'ACTIVE', now(), now())"
                        + " ON CONFLICT (id) DO NOTHING",
                id,
                nickname,
                role);
    }

    /** 다른 기능의 서비스처럼, 조치를 저장하는 트랜잭션 안에서 남긴다. */
    private void record(long adminId, AdminActionType type, AdminTargetType targetType, Long targetId, String reason) {
        transactionTemplate.executeWithoutResult(
                status -> adminFacade.recordAction(adminId, type, targetType, targetId, reason));
    }
}
