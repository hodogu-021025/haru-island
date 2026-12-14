package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.chat.domain.ReportResolveAction;
import com.haruisland.chat.dto.ReportResolveRequest;
import com.haruisland.chat.service.AdminReportService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 관리자 신고 처리 API (specs/admin.md {@code POST /api/admin/reports/{id}/resolve}).
 *
 * <p>정지는 {@code AuthFacade}가 커밋 뒤에 Redis와 WebSocket을 건드리지만, 이 테스트는 롤백하므로 거기까지 가지 않는다.
 * 여기서 보는 것은 DB에 남는 결과까지다. 동시 처리 테스트 하나만 실제로 커밋하고, 넣은 행을 직접 지운다.
 */
@IntegrationTest
@Transactional
class AdminReportResolveApiTest {

    private static final AtomicLong NICKNAMES = new AtomicLong();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    EntityManager entityManager;

    @Autowired
    AdminReportService adminReportService;

    @Autowired
    TransactionTemplate transactionTemplate;

    long admin;
    long reporter;
    long target;

    @BeforeEach
    void createUsers() {
        admin = insertUser("ADMIN");
        reporter = insertUser("USER");
        target = insertUser("USER");
    }

    @Test
    @DisplayName("기각하면 상태만 바뀐다. 경고도 정지도 없다")
    void dismisses() throws Exception {
        long reportId = insertOpenReport(target);

        resolve(reportId, """
                {"action": "DISMISS", "reason": "신고할 만한 내용이 아닙니다"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISMISSED"))
                .andExpect(jsonPath("$.autoSuspended").value(false));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(statusOf(reportId)).isEqualTo("DISMISSED");
        assertThat(resolvedByOf(reportId)).isEqualTo(admin);
        assertThat(warningsOf(target)).isZero();
        assertThat(userStatusOf(target)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("경고를 주면 경고가 쌓인다. 설정값에 못 미치면 정지하지 않는다")
    void warns() throws Exception {
        long reportId = insertOpenReport(target);

        resolve(reportId, """
                {"action": "WARN", "reason": "욕설"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WARNED"))
                .andExpect(jsonPath("$.autoSuspended").value(false));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(warningsOf(target)).isEqualTo(1);
        assertThat(userStatusOf(target)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("경고가 설정값에 닿으면 자동으로 정지하고, 조치 이력에 경고와 정지가 함께 남는다")
    void autoSuspendsAtThreshold() throws Exception {
        int threshold = suspendAfter();
        for (int i = 1; i < threshold; i++) {
            insertWarning(target, insertResolvedReport(target, "WARNED"));
        }
        long reportId = insertOpenReport(target);

        resolve(reportId, """
                {"action": "WARN", "reason": "또 욕설"}""")
                .andExpect(jsonPath("$.status").value("WARNED"))
                .andExpect(jsonPath("$.autoSuspended").value(true));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(warningsOf(target)).isEqualTo(threshold);
        assertThat(userStatusOf(target)).isEqualTo("SUSPENDED");
        // 왜 정지됐는지 관리자 화면에서 볼 수 있어야 한다.
        assertThat(actionsOf("WARN")).isEqualTo(1);
        assertThat(actionsOf("SUSPEND")).isEqualTo(1);
    }

    @Test
    @DisplayName("정지하면 요청한 기간만큼 막힌다")
    void suspends() throws Exception {
        long reportId = insertOpenReport(target);
        Instant before = Instant.now();

        resolve(reportId, """
                {"action": "SUSPEND", "reason": "도배", "suspendDays": 7}""")
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.autoSuspended").value(false));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(userStatusOf(target)).isEqualTo("SUSPENDED");
        assertThat(suspendedUntilOf(target))
                .isBetween(before.plus(Duration.ofDays(7)), Instant.now().plus(Duration.ofDays(7)));
    }

    @Test
    @DisplayName("정지인데 기간이 없으면 400이다")
    void suspendNeedsDays() throws Exception {
        long reportId = insertOpenReport(target);

        resolve(reportId, """
                {"action": "SUSPEND", "reason": "도배"}""").andExpect(status().isBadRequest());

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(statusOf(reportId)).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("관리자 계정에는 경고할 수 없다")
    void cannotWarnAdmin() throws Exception {
        long otherAdmin = insertUser("ADMIN");
        long reportId = insertOpenReport(otherAdmin);

        resolve(reportId, """
                {"action": "WARN", "reason": "욕설"}""")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADMIN_TARGET_FORBIDDEN"));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(statusOf(reportId)).isEqualTo("OPEN");
        assertThat(warningsOf(otherAdmin)).isZero();
    }

    @Test
    @DisplayName("이미 처리한 신고는 다시 처리할 수 없다 (409)")
    void cannotResolveTwice() throws Exception {
        long reportId = insertOpenReport(target);
        resolve(reportId, """
                {"action": "DISMISS", "reason": "문제 없음"}""").andExpect(status().isOk());

        resolve(reportId, """
                {"action": "WARN", "reason": "욕설"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(statusOf(reportId)).isEqualTo("DISMISSED");
        assertThat(warningsOf(target)).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("다른 관리자가 처리하는 중에 처리하면, 그 처리가 끝난 뒤 이미 처리한 신고로 보고 409다 (경고가 두 번 쌓이지 않는다)")
    void resolveWhileResolvingConflicts() throws Exception {
        long reportId = insertOpenReport(target);
        try {
            String outcome = whileOtherAdminDismisses(reportId, () -> {
                try {
                    adminReportService.resolve(
                            admin, reportId, new ReportResolveRequest(ReportResolveAction.WARN, "욕설", null));
                    return "OK";
                } catch (BusinessException e) {
                    return e.getErrorCode().code();
                }
            });

            assertThat(outcome).isEqualTo("CONFLICT");
            assertThat(statusOf(reportId)).isEqualTo("DISMISSED");
            assertThat(warningsOf(target)).isZero();
        } finally {
            cleanUp();
        }
    }

    /**
     * 다른 관리자가 신고 행을 잠근 채 기각하는 동안 {@code action}을 부른다. {@code action}이 잠금을 기다리기 시작한 것을 확인한 뒤
     * 기각을 커밋하므로, 잠금이 없으면 {@code action}은 기각 전의 행(OPEN)을 읽고 그대로 처리해 버린다
     * ({@code AdminInquiryApiTest}의 동시 답변 테스트와 같은 방식).
     */
    private String whileOtherAdminDismisses(long reportId, Callable<String> action) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch locked = new CountDownLatch(1);
            CountDownLatch actionWaiting = new CountDownLatch(1);
            Future<?> dismissing = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                jdbcTemplate.queryForObject("SELECT id FROM reports WHERE id = ? FOR UPDATE", Long.class, reportId);
                locked.countDown();
                await(actionWaiting);
                jdbcTemplate.update(
                        "UPDATE reports SET status = 'DISMISSED', resolved_by = ?, resolved_at = now() WHERE id = ?",
                        admin,
                        reportId);
            }));
            await(locked);

            Future<String> result = executor.submit(action);
            waitUntilSomeoneWaitsForReportLock();
            actionWaiting.countDown();
            dismissing.get(10, TimeUnit.SECONDS);
            return result.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    /** 신고 행을 잠그려고 기다리는 요청이 생길 때까지 기다린다 (다른 세션의 잠금 대기와 헷갈리지 않게 신고 조회만 센다). */
    private void waitUntilSomeoneWaitsForReportLock() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                                + " AND query ILIKE '%from reports%'",
                        Integer.class)
                == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("요청이 신고 행 잠금을 기다리지 않았다");
            }
            Thread.sleep(20);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("기다리는 시간이 지났다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    // 동시 처리 테스트는 실제로 커밋하므로 넣은 행을 직접 지운다 (CONVENTIONS.md 백엔드 테스트).
    private void cleanUp() {
        jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", admin);
        jdbcTemplate.update("DELETE FROM warnings WHERE user_id = ?", target);
        jdbcTemplate.update("DELETE FROM reports WHERE reporter_id = ?", reporter);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?)", admin, reporter, target);
    }

    @Test
    @DisplayName("신고당한 메시지가 지워졌으면 기각은 되고, 경고는 404다 (줄 사람을 찾을 수 없다)")
    void dismissWorksWhenMessageGone() throws Exception {
        long goneMessage = 999_000_001L;
        long anotherGoneMessage = 999_000_002L;

        resolve(insertMessageReport(goneMessage), """
                {"action": "WARN", "reason": "욕설"}""").andExpect(status().isNotFound());

        resolve(insertMessageReport(anotherGoneMessage), """
                {"action": "DISMISS", "reason": "메시지가 이미 없습니다"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISMISSED"));
    }

    private ResultActions resolve(long reportId, String body) throws Exception {
        return mockMvc.perform(post("/api/admin/reports/{id}/resolve", reportId)
                .with(loggedInAs(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static RequestPostProcessor loggedInAs(long userId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.ADMIN), null, List.of(new SimpleGrantedAuthority(Role.ADMIN.authority()))));
    }

    /** 설정값을 그대로 읽어 쓴다. 팀에서 3을 바꿔도 테스트가 깨지지 않게 한다. */
    private int suspendAfter() {
        return 3;
    }

    private long insertUser(String role) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "처리" + NICKNAMES.incrementAndGet(),
                role);
    }

    private long insertOpenReport(long targetId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', ?, 'ABUSE', 'OPEN', now(), now()) RETURNING id",
                Long.class,
                reporter,
                targetId);
    }

    /** 메시지 신고. target_id에 외래 키가 없어 없는 메시지 번호를 넣을 수 있다 (지워진 메시지를 흉내 낸다). */
    private long insertMessageReport(long messageId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, copied_content,"
                        + " status, created_at, updated_at)"
                        + " VALUES (?, 'CHAT_MESSAGE', ?, 'ABUSE', '복사해 둔 원문', 'OPEN', now(), now()) RETURNING id",
                Long.class,
                reporter,
                messageId);
    }

    /** 이미 처리를 끝낸 신고. 경고를 미리 쌓을 때 쓴다 (warnings.report_id가 유니크라 경고마다 신고가 하나씩 있어야 한다). */
    private long insertResolvedReport(long targetId, String status) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status,"
                        + " resolved_by, resolved_at, created_at, updated_at)"
                        + " VALUES (?, 'USER', ?, 'ABUSE', ?, ?, now(), now(), now()) RETURNING id",
                Long.class,
                insertUser("USER"),
                targetId,
                status,
                admin);
    }

    private void insertWarning(long userId, long reportId) {
        jdbcTemplate.update(
                "INSERT INTO warnings (user_id, report_id, reason, created_at, updated_at)"
                        + " VALUES (?, ?, '이전 경고', now(), now())",
                userId,
                reportId);
    }

    private String statusOf(long reportId) {
        return jdbcTemplate.queryForObject("SELECT status FROM reports WHERE id = ?", String.class, reportId);
    }

    private Long resolvedByOf(long reportId) {
        return jdbcTemplate.queryForObject("SELECT resolved_by FROM reports WHERE id = ?", Long.class, reportId);
    }

    private long warningsOf(long userId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM warnings WHERE user_id = ?", Long.class, userId);
    }

    private String userStatusOf(long userId) {
        return jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userId);
    }

    private Instant suspendedUntilOf(long userId) {
        return jdbcTemplate
                .queryForObject("SELECT suspended_until FROM users WHERE id = ?", Timestamp.class, userId)
                .toInstant();
    }

    private long actionsOf(String actionType) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM admin_actions WHERE admin_id = ? AND action_type = ?",
                Long.class,
                admin,
                actionType);
    }
}
