package com.haruisland.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.island.IslandFacade;
import com.haruisland.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

/** 관리자 회원 정지·해제 API (specs/admin.md "정지"). 인증 쪽 커밋 뒤 처리는 {@code SuspensionTest}가 본다. */
@IntegrationTest
class AdminSuspensionApiTest {

    private static final long ADMIN_ID = 10301;
    private static final long OTHER_ADMIN_ID = 10302;
    private static final long MEMBER_ID = 10303;
    private static final long SUSPENDED_ID = 10304;
    private static final long WITHDRAWN_ID = 10305;
    private static final long MISSING_ID = 10399;
    private static final List<Long> USER_IDS = List.of(ADMIN_ID, OTHER_ADMIN_ID, MEMBER_ID, SUSPENDED_ID, WITHDRAWN_ID);

    /** 한국 시각 2027-01-01 09:00 */
    private static final Instant SUSPENDED_UNTIL = Instant.parse("2027-01-01T00:00:00Z");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @MockitoBean
    IslandFacade islandFacade;

    @BeforeEach
    void setUp() {
        insertUser(ADMIN_ID, "정지관리자", "ADMIN", "ACTIVE", null);
        insertUser(OTHER_ADMIN_ID, "정지다른관리자", "ADMIN", "ACTIVE", null);
        insertUser(MEMBER_ID, "정지대상", "USER", "ACTIVE", null);
        insertUser(SUSPENDED_ID, "정지중회원", "USER", "SUSPENDED", SUSPENDED_UNTIL);
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, withdrawn_at, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, NULL, 'USER', 'WITHDRAWN', now(), now(), now())"
                        + " ON CONFLICT (id) DO NOTHING",
                WITHDRAWN_ID);
    }

    @AfterEach
    void cleanUp() {
        // 이 테스트는 실제로 커밋하므로, 넣은 행과 커밋 뒤 처리가 쓴 Redis 표시를 직접 지운다.
        jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id IN (?, ?)", ADMIN_ID, OTHER_ADMIN_ID);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?, ?, ?)", USER_IDS.toArray());
        redisTemplate.delete(USER_IDS.stream().map(id -> "suspended:" + id).toList());
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("기간을 골라 정지하면 기한이 그만큼 뒤로 잡히고, 사유가 기간과 함께 조치 이력에 남는다")
    void suspendsForDays() throws Exception {
        Instant before = Instant.now();

        suspend(MEMBER_ID, "{\"days\":7,\"reason\":\"  욕설 반복  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(MEMBER_ID))
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.suspendedUntil").exists());

        Instant until = suspendedUntil(MEMBER_ID);
        assertThat(until)
                .isBetween(before.plus(Duration.ofDays(7)), Instant.now().plus(Duration.ofDays(7)));
        assertThat(actions()).containsExactly("SUSPEND:USER:" + MEMBER_ID + ":7일 정지: 욕설 반복");
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("기간을 비우면 기한 없는 정지가 된다")
    void suspendsWithoutEnd() throws Exception {
        suspend(MEMBER_ID, "{\"days\":null,\"reason\":\"사칭\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.suspendedUntil").doesNotExist());

        assertThat(userStatus(MEMBER_ID)).isEqualTo("SUSPENDED");
        assertThat(suspendedUntil(MEMBER_ID)).isNull();
        assertThat(actions()).containsExactly("SUSPEND:USER:" + MEMBER_ID + ":기한 없는 정지: 사칭");
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("이미 정지 중인 회원을 다시 정지하면 기한을 새 값으로 바꾸고 다시 이력에 남긴다")
    void resuspendReplacesUntil() throws Exception {
        suspend(SUSPENDED_ID, "{\"reason\":\"계속 도배\"}").andExpect(status().isOk());

        assertThat(suspendedUntil(SUSPENDED_ID)).isNull();
        assertThat(actions()).containsExactly("SUSPEND:USER:" + SUSPENDED_ID + ":기한 없는 정지: 계속 도배");
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("다른 관리자도, 자기 자신도 정지할 수 없다 (403 ADMIN_TARGET_FORBIDDEN)")
    void cannotSuspendAdmins() throws Exception {
        for (long target : List.of(OTHER_ADMIN_ID, ADMIN_ID)) {
            suspend(target, "{\"days\":1,\"reason\":\"관리자\"}")
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ADMIN_TARGET_FORBIDDEN"));
            assertThat(userStatus(target)).isEqualTo("ACTIVE");
        }
        assertThat(actions()).isEmpty();
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("없는 회원은 404, 탈퇴한 회원은 409 MEMBER_WITHDRAWN이고 이력을 남기지 않는다")
    void missingAndWithdrawn() throws Exception {
        suspend(MISSING_ID, "{\"days\":1,\"reason\":\"없음\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        suspend(WITHDRAWN_ID, "{\"days\":1,\"reason\":\"탈퇴\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_WITHDRAWN"));
        mockMvc.perform(delete("/api/admin/members/{id}/suspension", MISSING_ID))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/admin/members/{id}/suspension", WITHDRAWN_ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_WITHDRAWN"));

        assertThat(actions()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"days\":1.5,\"reason\":\"소수\"}",
                "{\"days\":0,\"reason\":\"0일\"}",
                "{\"days\":366,\"reason\":\"너무 김\"}",
                "{\"days\":7,\"reason\":\"   \"}",
                "{\"days\":7}",
                "{\"days\":7,\"reason\":\"두 줄\\n사유\"}"
            })
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("기간이 1~365 정수가 아니거나 사유가 비었거나 여러 줄이면 400이고 정지하지 않는다")
    void rejectsInvalidRequest(String body) throws Exception {
        suspend(MEMBER_ID, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        assertThat(userStatus(MEMBER_ID)).isEqualTo("ACTIVE");
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("정지를 풀면 ACTIVE가 되고, 풀린 정지의 기한을 한국 시각으로 이력에 남긴다")
    void unsuspends() throws Exception {
        mockMvc.perform(delete("/api/admin/members/{id}/suspension", SUSPENDED_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.suspendedUntil").doesNotExist());

        assertThat(userStatus(SUSPENDED_ID)).isEqualTo("ACTIVE");
        assertThat(actions()).containsExactly("UNSUSPEND:USER:" + SUSPENDED_ID + ":2027-01-01 09:00까지 정지 해제");
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("정지 중이 아닌 회원을 풀어도 오류가 아니고, 바뀐 것이 없으니 이력에 남기지 않는다")
    void unsuspendActiveMember() throws Exception {
        mockMvc.perform(delete("/api/admin/members/{id}/suspension", MEMBER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertThat(actions()).isEmpty();
    }

    @Test
    @DisplayName("두 관리자가 같은 회원을 동시에 풀면, 뒤의 요청은 앞의 해제가 끝나길 기다렸다가 풀린 상태를 보고 이력을 남기지 않는다")
    void concurrentUnsuspendRecordsOnce() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch locked = new CountDownLatch(1);
            CountDownLatch requestWaiting = new CountDownLatch(1);
            // 다른 관리자가 회원 행을 잠근 채 해제하고 이력을 남기는 중
            Future<?> otherAdmin = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, SUSPENDED_ID);
                locked.countDown();
                await(requestWaiting);
                jdbcTemplate.update(
                        "UPDATE users SET status = 'ACTIVE', suspended_until = NULL WHERE id = ?", SUSPENDED_ID);
                jdbcTemplate.update(
                        "INSERT INTO admin_actions (admin_id, action_type, target_type, target_id, reason, created_at,"
                                + " updated_at) VALUES (?, 'UNSUSPEND', 'USER', ?, '먼저 한 해제', now(), now())",
                        OTHER_ADMIN_ID,
                        SUSPENDED_ID);
            }));
            await(locked);

            Future<Integer> request =
                    executor.submit(() -> mockMvc.perform(delete("/api/admin/members/{id}/suspension", SUSPENDED_ID)
                                    .with(loggedInAs(ADMIN_ID)))
                            .andReturn()
                            .getResponse()
                            .getStatus());
            waitUntilSomeoneWaitsForUserLock();
            requestWaiting.countDown();
            otherAdmin.get(10, TimeUnit.SECONDS);

            assertThat(request.get(10, TimeUnit.SECONDS)).isEqualTo(200);
        } finally {
            executor.shutdownNow();
        }

        assertThat(userStatus(SUSPENDED_ID)).isEqualTo("ACTIVE");
        assertThat(actions()).containsExactly("UNSUSPEND:USER:" + SUSPENDED_ID + ":먼저 한 해제");
    }

    @Test
    @WithAuthUser(userId = MEMBER_ID, role = Role.USER)
    @DisplayName("관리자가 아니면 정지할 수 없다")
    void requiresAdmin() throws Exception {
        suspend(SUSPENDED_ID, "{\"days\":1,\"reason\":\"권한 없음\"}").andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/members/{id}/suspension", SUSPENDED_ID))
                .andExpect(status().isForbidden());

        assertThat(userStatus(SUSPENDED_ID)).isEqualTo("SUSPENDED");
    }

    /** 회원 행을 잠그려고 기다리는 요청이 생길 때까지 기다린다 (다른 세션의 잠금 대기와 헷갈리지 않게 회원 조회만 센다). */
    private void waitUntilSomeoneWaitsForUserLock() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                                + " AND query ILIKE '%from users%for%update%'",
                        Integer.class)
                == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("요청이 회원 행 잠금을 기다리지 않았다");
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

    private static RequestPostProcessor loggedInAs(long adminId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(adminId, Role.ADMIN), null, List.of(new SimpleGrantedAuthority(Role.ADMIN.authority()))));
    }

    private ResultActions suspend(long userId, String body) throws Exception {
        return mockMvc.perform(post("/api/admin/members/{id}/suspension", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String userStatus(long userId) {
        return jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userId);
    }

    private Instant suspendedUntil(long userId) {
        Timestamp until =
                jdbcTemplate.queryForObject("SELECT suspended_until FROM users WHERE id = ?", Timestamp.class, userId);
        return until == null ? null : until.toInstant();
    }

    private List<String> actions() {
        return jdbcTemplate.queryForList(
                "SELECT action_type || ':' || target_type || ':' || target_id || ':' || reason FROM admin_actions"
                        + " WHERE admin_id IN (?, ?) ORDER BY id",
                String.class,
                ADMIN_ID,
                OTHER_ADMIN_ID);
    }

    private void insertUser(long id, String nickname, String role, String status, Instant suspendedUntil) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, suspended_until, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, ?, ?, ?, ?, now(), now()) ON CONFLICT (id) DO NOTHING",
                id,
                nickname,
                role,
                status,
                suspendedUntil == null ? null : Timestamp.from(suspendedUntil));
    }
}
