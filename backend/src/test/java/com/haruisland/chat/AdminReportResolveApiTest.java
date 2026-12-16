package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.AuthFacade;
import com.haruisland.chat.config.WarningProperties;
import com.haruisland.chat.domain.ReportResolveAction;
import com.haruisland.chat.dto.ReportResolveRequest;
import com.haruisland.chat.dto.ReportResolveResponse;
import com.haruisland.chat.service.AdminReportService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.transaction.TestTransaction;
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
 * 여기서 보는 것은 DB에 남는 결과까지다. 동시 처리 테스트 둘만 실제로 커밋하고, 넣은 행은 {@link #deleteCommittedRows}가 지운다.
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
    AuthFacade authFacade;

    @Autowired
    WarningProperties warningProperties;

    @Autowired
    TransactionTemplate transactionTemplate;

    /** 이 테스트가 넣은 회원. 커밋하는 테스트가 끝나면 지운다. */
    final List<Long> users = new ArrayList<>();

    long admin;
    long reporter;
    long target;

    @BeforeEach
    void createUsers() {
        admin = insertUser("ADMIN");
        reporter = insertUser("USER");
        target = insertUser("USER");
    }

    /**
     * 커밋하는 테스트(동시 처리)가 남긴 행을 지운다 (CONVENTIONS.md 백엔드 테스트). 롤백하는 테스트는 지울 것이 없어 건너뛴다.
     *
     * <p>테스트 본문의 {@code finally}가 아니라 여기서 지운다. {@code finally}에서 지우다 오류가 나면 그 오류가 앞의 단언 실패를
     * 덮어, 테스트가 왜 깨졌는지 보이지 않는다.
     */
    @AfterEach
    void deleteCommittedRows() {
        if (TestTransaction.isActive()) {
            return;
        }
        // 정지가 커밋됐으면 Redis에 정지 표시가 남는다. 해제해서 함께 지운다.
        authFacade.unsuspend(target);
        jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", admin);
        jdbcTemplate.update("DELETE FROM warnings WHERE user_id = ?", target);
        for (long user : users) {
            jdbcTemplate.update("DELETE FROM reports WHERE reporter_id = ?", user);
        }
        for (long user : users) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", user);
        }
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
    @DisplayName("메시지 신고에 경고를 주면 그 메시지를 보낸 사람이 받는다")
    void warnsMessageSender() throws Exception {
        long reportId = insertMessageReport(insertMessage(target));

        resolve(reportId, """
                {"action": "WARN", "reason": "욕설"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WARNED"));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(warningsOf(target)).isEqualTo(1);
        assertThat(actionsOf("WARN")).isEqualTo(1);
    }

    @Test
    @DisplayName("경고가 설정값에 닿으면 자동으로 정지하고, 조치 이력에 경고와 정지가 함께 남는다")
    void autoSuspendsAtThreshold() throws Exception {
        pileWarnings(suspendAfter() - 1);
        long reportId = insertOpenReport(target);

        resolve(reportId, """
                {"action": "WARN", "reason": "또 욕설"}""")
                .andExpect(jsonPath("$.status").value("WARNED"))
                .andExpect(jsonPath("$.autoSuspended").value(true));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(warningsOf(target)).isEqualTo(suspendAfter());
        assertThat(userStatusOf(target)).isEqualTo("SUSPENDED");
        // 왜 정지됐는지 관리자 화면에서 볼 수 있어야 한다.
        assertThat(actionsOf("WARN")).isEqualTo(1);
        assertThat(actionsOf("SUSPEND")).isEqualTo(1);
    }

    @Test
    @DisplayName("기한 없는 정지 중이면 경고가 설정값에 닿아도 그대로 둔다 (자동 정지 기간으로 줄이지 않는다)")
    void autoSuspendKeepsIndefiniteSuspension() throws Exception {
        pileWarnings(suspendAfter() - 1);
        suspendUntil(target, null);
        long reportId = insertOpenReport(target);

        resolve(reportId, """
                {"action": "WARN", "reason": "또 욕설"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WARNED"))
                .andExpect(jsonPath("$.autoSuspended").value(false));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(warningsOf(target)).isEqualTo(suspendAfter());
        assertThat(userStatusOf(target)).isEqualTo("SUSPENDED");
        assertThat(suspendedUntilOf(target)).isNull();
        // 정지를 새로 건 것이 아니므로 정지 이력도 남기지 않는다.
        assertThat(actionsOf("SUSPEND")).isZero();
    }

    @Test
    @DisplayName("자동 정지 기간보다 긴 정지 중이면 경고가 설정값에 닿아도 기한을 줄이지 않는다")
    void autoSuspendKeepsLongerSuspension() throws Exception {
        Instant longer = Instant.now()
                .plus(warningProperties.suspendFor())
                .plus(Duration.ofDays(23))
                .truncatedTo(ChronoUnit.MILLIS);
        pileWarnings(suspendAfter() - 1);
        suspendUntil(target, longer);
        long reportId = insertOpenReport(target);

        resolve(reportId, """
                {"action": "WARN", "reason": "또 욕설"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoSuspended").value(false));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(suspendedUntilOf(target)).isEqualTo(longer);
        assertThat(actionsOf("SUSPEND")).isZero();
    }

    @Test
    @DisplayName("자동 정지 기간보다 짧은 정지 중이면 경고가 설정값에 닿을 때 기한을 늘린다")
    void autoSuspendExtendsShorterSuspension() throws Exception {
        pileWarnings(suspendAfter() - 1);
        suspendUntil(target, Instant.now().plus(Duration.ofHours(1)));
        long reportId = insertOpenReport(target);
        Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);

        resolve(reportId, """
                {"action": "WARN", "reason": "또 욕설"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoSuspended").value(true));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(suspendedUntilOf(target))
                .isBetween(
                        before.plus(warningProperties.suspendFor()),
                        Instant.now().plus(warningProperties.suspendFor()));
        assertThat(actionsOf("SUSPEND")).isEqualTo(1);
    }

    @Test
    @DisplayName("정지하면 요청한 기간만큼 막힌다")
    void suspends() throws Exception {
        long reportId = insertOpenReport(target);
        Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);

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
    @DisplayName("사유가 없거나 보이는 글자가 하나도 없으면 400이다 (기각·경고·정지 모두)")
    void reasonIsRequired() throws Exception {
        long reportId = insertOpenReport(target);
        List<String> bodies = List.of(
                // 사유를 아예 안 보냄
                """
                {"action": "WARN"}""",
                // 공백만
                """
                {"action": "WARN", "reason": "   "}""",
                // 전각 공백·폭 없는 공백·줄바꿈 없는 공백: 눈에는 빈 글인데 @NotBlank는 통과시킨다
                """
                {"action": "WARN", "reason": "\\u3000\\u200B\\u00A0"}""",
                """
                {"action": "DISMISS"}""",
                """
                {"action": "SUSPEND", "suspendDays": 7}""");

        for (String body : bodies) {
            resolve(reportId, body).andExpect(status().isBadRequest());
        }

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(statusOf(reportId)).isEqualTo("OPEN");
        assertThat(warningsOf(target)).isZero();
        assertThat(userStatusOf(target)).isEqualTo("ACTIVE");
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
    @DisplayName("탈퇴한 회원에게는 경고할 수 없다. 경고 수와 상관없이 처음부터 409다")
    void cannotWarnWithdrawnMember() throws Exception {
        long withdrawn = insertWithdrawnUser();
        long reportId = insertOpenReport(withdrawn);

        resolve(reportId, """
                {"action": "WARN", "reason": "욕설"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_WITHDRAWN"));

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(statusOf(reportId)).isEqualTo("OPEN");
        assertThat(warningsOf(withdrawn)).isZero();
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

        String outcome = whileOtherAdminHolds(
                "reports",
                reportId,
                () -> jdbcTemplate.update(
                        "UPDATE reports SET status = 'DISMISSED', resolved_by = ?, resolved_at = now() WHERE id = ?",
                        admin,
                        reportId),
                () -> {
                    try {
                        warn(reportId);
                        return "OK";
                    } catch (BusinessException e) {
                        return e.getErrorCode().code();
                    }
                });

        assertThat(outcome).isEqualTo("CONFLICT");
        assertThat(statusOf(reportId)).isEqualTo("DISMISSED");
        assertThat(warningsOf(target)).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("서로 다른 신고로 같은 회원에게 경고가 동시에 들어가도, 둘을 모두 세어 설정값에 닿으면 정지한다")
    void concurrentWarningsStillSuspend() throws Exception {
        // 설정값보다 둘 모자라게 쌓아 둔다. 동시에 들어오는 두 건을 모두 세어야 설정값에 닿는다.
        pileWarnings(suspendAfter() - 2);
        long otherReport = insertResolvedReport(target, "WARNED");
        long reportId = insertOpenReport(target);

        ReportResolveResponse response =
                whileOtherAdminHolds("users", target, () -> insertWarning(target, otherReport), () -> warn(reportId));

        assertThat(response.autoSuspended()).isTrue();
        assertThat(warningsOf(target)).isEqualTo(suspendAfter());
        assertThat(userStatusOf(target)).isEqualTo("SUSPENDED");
        assertThat(actionsOf("SUSPEND")).isEqualTo(1);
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

    /** 서비스를 바로 불러 경고를 준다. 다른 스레드에서 부르는 동시 처리 테스트가 쓴다. */
    private ReportResolveResponse warn(long reportId) {
        return adminReportService.resolve(
                admin, reportId, new ReportResolveRequest(ReportResolveAction.WARN, "욕설", null));
    }

    /**
     * 다른 관리자의 트랜잭션이 {@code table}의 행 하나를 잠그고 있는 동안 {@code action}을 부른다.
     *
     * <p>{@code action}이 그 잠금을 기다리기 시작한 것을 확인한 뒤에야 다른 트랜잭션이 {@code change}를 하고 커밋한다. 그래서
     * {@code action}이 행을 잠그고 읽지 않으면 기다리지 않아 여기서 실패하고, 잠그고 읽으면 {@code change}가 커밋된 뒤의 값을
     * 본다 ({@code AdminInquiryApiTest}의 동시 답변 테스트와 같은 방식).
     *
     * <p>행은 {@code FOR NO KEY UPDATE}로 잠근다. {@code FOR UPDATE}로 잠그면 그 행을 가리키는 INSERT(외래 키 확인)까지
     * 기다리게 되어, 잠그고 읽지 않는 코드도 우연히 기다렸다가 통과해 버린다.
     */
    private <T> T whileOtherAdminHolds(String table, long rowId, Runnable change, Callable<T> action) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch locked = new CountDownLatch(1);
            CountDownLatch actionWaiting = new CountDownLatch(1);
            Future<?> other = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                jdbcTemplate.queryForObject(
                        "SELECT id FROM " + table + " WHERE id = ? FOR NO KEY UPDATE", Long.class, rowId);
                locked.countDown();
                await(actionWaiting);
                change.run();
            }));
            await(locked);

            Future<T> result = executor.submit(action);
            waitUntilWaitingForLock(table, result);
            actionWaiting.countDown();
            other.get(10, TimeUnit.SECONDS);
            return result.get(10, TimeUnit.SECONDS);
        } finally {
            // 두 스레드가 다 끝난 뒤에 돌아간다. 아직 도는 요청이 남아 있으면 테스트 뒤의 행 지우기와 엇갈린다.
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    /** 요청이 {@code table}의 행을 잠그고 읽으려고 기다리기 시작할 때까지 기다린다. 기다리지 않고 끝나 버리면 실패다. */
    private void waitUntilWaitingForLock(String table, Future<?> action) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' AND query ILIKE ?",
                        Integer.class,
                        "%from " + table + "%")
                == 0) {
            if (action.isDone()) {
                throw new AssertionError("요청이 " + table + " 행 잠금을 기다리지 않고 끝났다 (잠그고 읽지 않는다)");
            }
            if (System.nanoTime() > deadline) {
                throw new AssertionError("요청이 " + table + " 행을 잠그고 읽으려고 기다리지 않았다");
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

    private static RequestPostProcessor loggedInAs(long userId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.ADMIN), null, List.of(new SimpleGrantedAuthority(Role.ADMIN.authority()))));
    }

    /** 설정값을 그대로 읽어 쓴다. 팀에서 3을 바꿔도 테스트가 깨지지 않게 한다. */
    private int suspendAfter() {
        return warningProperties.suspendAfter();
    }

    private long insertUser(String role) {
        long id = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "처리" + NICKNAMES.incrementAndGet(),
                role);
        users.add(id);
        return id;
    }

    private long insertWithdrawnUser() {
        long id = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, withdrawn_at, created_at, updated_at)"
                        + " VALUES (NULL, 'USER', 'WITHDRAWN', now(), now(), now()) RETURNING id",
                Long.class);
        users.add(id);
        return id;
    }

    /** 이미 정지 중인 회원으로 만든다. {@code until}이 null이면 기한 없는 정지다. */
    private void suspendUntil(long userId, Instant until) {
        jdbcTemplate.update(
                "UPDATE users SET status = 'SUSPENDED', suspended_until = ? WHERE id = ?",
                until == null ? null : Timestamp.from(until),
                userId);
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

    /** 그 회원이 자기 섬에서 보낸 메시지. */
    private long insertMessage(long senderId) {
        long islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                senderId);
        return jdbcTemplate.queryForObject(
                "INSERT INTO chat_messages (island_id, sender_id, content, blinded, sent_at)"
                        + " VALUES (?, ?, '욕설', false, now()) RETURNING id",
                Long.class,
                islandId,
                senderId);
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

    /** 그 회원에게 경고를 {@code count}건 미리 쌓아 둔다. */
    private void pileWarnings(int count) {
        for (int i = 0; i < count; i++) {
            insertWarning(target, insertResolvedReport(target, "WARNED"));
        }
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

    /** 정지 기한. 기한 없는 정지이거나 정지 중이 아니면 null. */
    private Instant suspendedUntilOf(long userId) {
        Timestamp until =
                jdbcTemplate.queryForObject("SELECT suspended_until FROM users WHERE id = ?", Timestamp.class, userId);
        return until == null ? null : until.toInstant();
    }

    private long actionsOf(String actionType) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM admin_actions WHERE admin_id = ? AND action_type = ?",
                Long.class,
                admin,
                actionType);
    }
}
