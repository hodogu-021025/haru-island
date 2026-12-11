package com.haruisland.chat;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 신고 목록 API (specs/admin.md {@code GET /api/admin/reports}).
 *
 * <p>{@code @Transactional}로 테스트마다 롤백하므로 이 테스트가 넣은 신고만 목록에 나온다.
 */
@IntegrationTest
@Transactional
class AdminReportApiTest {

    private static final AtomicLong NICKNAMES = new AtomicLong();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    long admin;
    long reporter;

    @BeforeEach
    void createUsers() {
        admin = insertUser("ADMIN");
        reporter = insertUser("USER");
    }

    @Test
    @DisplayName("최근 것부터 주고, 신고자 이름을 붙인다. 처리 전이면 처리한 관리자가 null이다")
    void listsNewestFirst() throws Exception {
        long older = insertOpenReport(reporter, insertUser("USER"));
        long newer = insertOpenReport(reporter, insertUser("USER"));

        list("").andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(newer))
                .andExpect(jsonPath("$.items[1].id").value(older))
                .andExpect(jsonPath("$.items[0].status").value("OPEN"))
                .andExpect(jsonPath("$.items[0].reporterId").value(reporter))
                .andExpect(jsonPath("$.items[0].reporterName").value(nameOf(reporter)))
                .andExpect(jsonPath("$.items[0].copiedContent").doesNotExist())
                .andExpect(jsonPath("$.items[0].resolvedBy").doesNotExist())
                .andExpect(jsonPath("$.items[0].resolvedByName").doesNotExist())
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    @DisplayName("메시지 신고는 복사해 둔 원문을 함께 준다 (관리자가 처리를 정하는 근거)")
    void showsCopiedContent() throws Exception {
        insertMessageReport(reporter, 777L, "욕설입니다");

        list("").andExpect(jsonPath("$.items[0].targetType").value("CHAT_MESSAGE"))
                .andExpect(jsonPath("$.items[0].targetId").value(777))
                .andExpect(jsonPath("$.items[0].copiedContent").value("욕설입니다"));
    }

    @Test
    @DisplayName("status로 거른다. 처리한 신고는 처리한 관리자 이름이 붙는다")
    void filtersByStatus() throws Exception {
        insertOpenReport(reporter, insertUser("USER"));
        long warned = insertResolvedReport(reporter, insertUser("USER"), "WARNED", admin);

        list("?status=WARNED")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(warned))
                .andExpect(jsonPath("$.items[0].resolvedBy").value(admin))
                .andExpect(jsonPath("$.items[0].resolvedByName").value(nameOf(admin)));

        list("?status=OPEN").andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    @DisplayName("size보다 많으면 hasMore가 true이고, before로 다음 쪽을 받는다")
    void pagesWithBeforeCursor() throws Exception {
        long first = insertOpenReport(reporter, insertUser("USER"));
        long second = insertOpenReport(reporter, insertUser("USER"));
        long third = insertOpenReport(reporter, insertUser("USER"));

        list("?size=2")
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(third))
                .andExpect(jsonPath("$.items[1].id").value(second))
                .andExpect(jsonPath("$.hasMore").value(true));

        list("?size=2&before=" + second)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    @DisplayName("size는 1~100까지다")
    void sizeIsBounded() throws Exception {
        list("?size=0").andExpect(status().isBadRequest());
        list("?size=101").andExpect(status().isBadRequest());
    }

    /** 닉네임은 테스트끼리 번호를 나눠 써서 고정 문자열로 견줄 수 없다. 실제 값을 읽어 온다. */
    private String nameOf(long userId) {
        return jdbcTemplate.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, userId);
    }

    private ResultActions list(String query) throws Exception {
        return mockMvc.perform(get("/api/admin/reports" + query).with(loggedInAs(admin)));
    }

    private static RequestPostProcessor loggedInAs(long userId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.ADMIN), null, List.of(new SimpleGrantedAuthority(Role.ADMIN.authority()))));
    }

    private long insertUser(String role) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "신고" + NICKNAMES.incrementAndGet(),
                role);
    }

    /** 아직 처리하지 않은 회원 신고. 회원 신고라 복사할 원문이 없다 (ck_reports_copied_content). */
    private long insertOpenReport(long reporterId, long targetId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', ?, 'ABUSE', 'OPEN', now(), now()) RETURNING id",
                Long.class,
                reporterId,
                targetId);
    }

    /** 메시지 신고. target_id에는 FK가 없어 실제 메시지 행이 없어도 된다. */
    private long insertMessageReport(long reporterId, long messageId, String copiedContent) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, copied_content,"
                        + " status, created_at, updated_at)"
                        + " VALUES (?, 'CHAT_MESSAGE', ?, 'ABUSE', ?, 'OPEN', now(), now()) RETURNING id",
                Long.class,
                reporterId,
                messageId,
                copiedContent);
    }

    /** 처리를 끝낸 신고. 처리한 관리자와 시각은 함께 있어야 한다 (ck_reports_resolved_fields). */
    private long insertResolvedReport(long reporterId, long targetId, String status, long adminId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status,"
                        + " resolved_by, resolved_at, created_at, updated_at)"
                        + " VALUES (?, 'USER', ?, 'ABUSE', ?, ?, now(), now(), now()) RETURNING id",
                Long.class,
                reporterId,
                targetId,
                status,
                adminId);
    }
}
