package com.haruisland.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.shop.service.AdminWalletService;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 관리자 회원 재화 보기·지급·회수 ({@code GET /api/admin/members/{id}/wallet}, {@code POST .../grant · /revoke}). 테스트마다 롤백한다. */
@IntegrationTest
@Transactional
class AdminWalletApiTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    AdminWalletService adminWalletService;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    EntityManager entityManager;

    @Test
    @DisplayName("지급하면 잔액이 늘고, ADMIN_GRANT 내역이 그 조치(CURRENCY_GRANT) id와 이어져 남는다")
    void grant() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(30);

        adjust("grant", adminId, userId, 70, "  이벤트 보상  ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.balance").value(100));

        assertThat(balanceOf(userId)).isEqualTo(100L);
        assertThat(ledgerOf(userId)).containsExactly("ADMIN_GRANT:70");
        assertThat(actionsOf(userId)).containsExactly("CURRENCY_GRANT:" + adminId + ":이벤트 보상");
        assertThat(ledgerLinkedToAction(userId)).isTrue();
    }

    @Test
    @DisplayName("회수하면 잔액이 줄고 ADMIN_REVOKE 내역과 CURRENCY_REVOKE 조치가 남는다. 잔액 전부도 회수할 수 있다")
    void revoke() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(100);

        adjust("revoke", adminId, userId, 40, "잘못 지급")
                .andExpect(jsonPath("$.balance").value(60));
        adjust("revoke", adminId, userId, 60, "잘못 지급")
                .andExpect(jsonPath("$.balance").value(0));

        assertThat(balanceOf(userId)).isZero();
        assertThat(ledgerOf(userId)).containsExactly("ADMIN_REVOKE:-40", "ADMIN_REVOKE:-60");
        assertThat(actionsOf(userId))
                .containsExactly("CURRENCY_REVOKE:" + adminId + ":잘못 지급", "CURRENCY_REVOKE:" + adminId + ":잘못 지급");
        assertThat(ledgerLinkedToAction(userId)).isTrue();
    }

    @Test
    @DisplayName("잔액보다 많이 회수하면 409이고, 잔액·내역·조치 이력이 그대로다")
    void revokeMoreThanBalance() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(50);

        adjust("revoke", adminId, userId, 51, "사유")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"))
                .andExpect(jsonPath("$.message").value("잔액(50)보다 많이 회수할 수 없습니다"));

        assertThat(balanceOf(userId)).isEqualTo(50L);
        assertThat(ledgerOf(userId)).isEmpty();
        assertThat(actionsOf(userId)).isEmpty();
    }

    @Test
    @DisplayName("자기 계정에는 지급·회수할 수 없어 403이다. 다른 관리자 계정에는 지급할 수 있다")
    void self() throws Exception {
        long adminId = insertUser("ADMIN");
        jdbcTemplate.update(
                "INSERT INTO wallets (user_id, balance, created_at, updated_at) VALUES (?, 100, now(), now())",
                adminId);

        adjust("grant", adminId, adminId, 10, "사유")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADMIN_TARGET_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("자기 계정에는 재화를 지급하거나 회수할 수 없습니다"));
        adjust("revoke", adminId, adminId, 10, "사유").andExpect(status().isForbidden());
        assertThat(balanceOf(adminId)).isEqualTo(100L);
        assertThat(actionsOf(adminId)).isEmpty();

        long otherAdmin = insertUser("ADMIN");
        adjust("grant", otherAdmin, adminId, 10, "테스트 계정")
                .andExpect(jsonPath("$.balance").value(110));
    }

    @Test
    @DisplayName("회원 재화 보기: 잔액과 내역을 최근 것부터 주고, 관련 결제·아이템·조치 id가 있으며 before로 다음 쪽을 넘긴다")
    void detail() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(0);
        adjust("grant", adminId, userId, 100, "보상").andExpect(status().isOk());
        adjust("revoke", adminId, userId, 30, "회수").andExpect(status().isOk());
        adjust("grant", adminId, userId, 5, "보상").andExpect(status().isOk());
        long itemId = jdbcTemplate.queryForObject("SELECT id FROM items ORDER BY id LIMIT 1", Long.class);
        long purchaseId = jdbcTemplate.queryForObject(
                "INSERT INTO currency_ledger (user_id, amount, reason, item_id, created_at, updated_at)"
                        + " VALUES (?, -5, 'PURCHASE', ?, now(), now()) RETURNING id",
                Long.class,
                userId,
                itemId);
        List<Long> actionIds = jdbcTemplate.queryForList(
                "SELECT id FROM admin_actions WHERE target_type = 'USER' AND target_id = ? ORDER BY id",
                Long.class,
                userId);

        mockMvc.perform(get("/api/admin/members/{id}/wallet", userId)
                        .param("size", "2")
                        .with(loggedInAs(adminId, Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.balance").value(75))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.entries.length()").value(2))
                .andExpect(jsonPath("$.entries[0].id").value(purchaseId))
                .andExpect(jsonPath("$.entries[0].reason").value("PURCHASE"))
                .andExpect(jsonPath("$.entries[0].itemId").value(itemId))
                .andExpect(jsonPath("$.entries[0].adminActionId").doesNotExist())
                .andExpect(jsonPath("$.entries[1].reason").value("ADMIN_GRANT"))
                .andExpect(jsonPath("$.entries[1].amount").value(5))
                .andExpect(jsonPath("$.entries[1].adminActionId").value(actionIds.get(2)));

        long secondId = jdbcTemplate.queryForObject(
                "SELECT id FROM currency_ledger WHERE user_id = ? ORDER BY id DESC OFFSET 1 LIMIT 1",
                Long.class,
                userId);
        mockMvc.perform(get("/api/admin/members/{id}/wallet", userId)
                        .param("before", String.valueOf(secondId))
                        .param("size", "2")
                        .with(loggedInAs(adminId, Role.ADMIN)))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.entries[0].reason").value("ADMIN_REVOKE"))
                .andExpect(jsonPath("$.entries[0].amount").value(-30))
                .andExpect(jsonPath("$.entries[0].adminActionId").value(actionIds.get(1)))
                .andExpect(jsonPath("$.entries[1].reason").value("ADMIN_GRANT"))
                .andExpect(jsonPath("$.entries[1].adminActionId").value(actionIds.get(0)));
    }

    @Test
    @DisplayName("회원 재화 보기: 지갑이 없으면 404, size가 1~100 밖이면 400, 관리자가 아니면 403이다")
    void detailErrors() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(10);
        long withdrawn = insertUser("USER");

        mockMvc.perform(get("/api/admin/members/{id}/wallet", withdrawn).with(loggedInAs(adminId, Role.ADMIN)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(get("/api/admin/members/{id}/wallet", userId)
                        .param("size", "101")
                        .with(loggedInAs(adminId, Role.ADMIN)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/members/{id}/wallet", userId).with(loggedInAs(userId, Role.USER)))
                .andExpect(status().isForbidden());
    }

    // DB 제약 테스트는 실패한 문장 뒤로 트랜잭션을 더 쓸 수 없어서(PostgreSQL) 경우마다 나눈다.
    @Test
    @DisplayName("DB도 관리자 지급·회수 내역에 조치 id가 없으면 막는다")
    void ledgerRequiresAdminAction() {
        long userId = insertUserWithBalance(0);

        assertThatThrownBy(() -> insertAdminGrantLedger(userId, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_currency_ledger_admin_action");
    }

    @Test
    @DisplayName("DB도 관리자 지급·회수 내역이 없는 조치를 가리키면 막는다")
    void ledgerAdminActionMustExist() {
        long userId = insertUserWithBalance(0);
        long missingAction =
                jdbcTemplate.queryForObject("SELECT COALESCE(MAX(id), 0) + 1000 FROM admin_actions", Long.class);

        assertThatThrownBy(() -> insertAdminGrantLedger(userId, missingAction))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_currency_ledger_admin_action_id");
    }

    @Test
    @DisplayName("없는 회원이나 탈퇴해 지갑이 없는 회원이면 404다")
    void noWallet() throws Exception {
        long adminId = insertUser("ADMIN");
        long withdrawn = insertUser("USER");

        adjust("grant", adminId, withdrawn, 10, "사유")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("회원을 찾을 수 없습니다"));
        adjust("revoke", adminId, withdrawn, 10, "사유").andExpect(status().isNotFound());
        long missing = jdbcTemplate.queryForObject("SELECT COALESCE(MAX(id), 0) + 1000 FROM users", Long.class);
        adjust("grant", adminId, missing, 10, "사유").andExpect(status().isNotFound());

        assertThat(actionsOf(withdrawn)).isEmpty();
    }

    @Test
    @DisplayName("수량이 없거나 1~1,000,000 밖이면, 사유가 없거나 200자를 넘으면 400이고, 관리자가 아니면 403이다")
    void validationAndAuth() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(100);

        adjust("grant", adminId, userId, 0, "사유")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        adjust("revoke", adminId, userId, -1, "사유").andExpect(status().isBadRequest());
        adjust("grant", adminId, userId, 1_000_001, "사유").andExpect(status().isBadRequest());
        adjust("grant", adminId, userId, 10, "   ").andExpect(status().isBadRequest());
        // 전각 공백(U+3000)만 적은 사유. 앞뒤를 떼면 빈 글이 되어 조치 이력에 사유 없이 남는다.
        adjust("grant", adminId, userId, 10, "\u3000\u3000").andExpect(status().isBadRequest());
        adjust("grant", adminId, userId, 10, "가".repeat(201)).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/admin/members/{id}/wallet/grant", userId)
                        .with(loggedInAs(adminId, Role.ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"사유\"}"))
                .andExpect(status().isBadRequest());
        for (String amount : List.of("1.5", "\"열\"", "99999999999999999999")) {
            mockMvc.perform(post("/api/admin/members/{id}/wallet/grant", userId)
                            .with(loggedInAs(adminId, Role.ADMIN))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"amount\":" + amount + ",\"reason\":\"사유\"}"))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/admin/members/{id}/wallet/grant", userId)
                        .with(loggedInAs(userId, Role.USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"reason\":\"사유\"}"))
                .andExpect(status().isForbidden());

        assertThat(balanceOf(userId)).isEqualTo(100L);
        assertThat(ledgerOf(userId)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("회수 요청이 겹쳐도 한 번만 반영하고, 같은 요청 번호면 두 요청에 성공을 돌려준다")
    void concurrentRevoke(boolean replay) throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        long adminId = tx.execute(status -> insertUser("ADMIN"));
        long userId = tx.execute(status -> insertUserWithBalance(100));
        UUID requestId = replay ? UUID.randomUUID() : null;
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                Callable<String> revoke = () -> {
                    ready.countDown();
                    start.await();
                    try {
                        var result = adminWalletService.revoke(adminId, userId, 80, "사유", requestId);
                        return "OK:" + result.balance() + ":" + result.replayed();
                    } catch (BusinessException e) {
                        return e.getErrorCode().code();
                    }
                };
                results.add(executor.submit(revoke));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get(10, TimeUnit.SECONDS));
            }

            assertThat(outcomes)
                    .containsExactlyInAnyOrder("OK:20:false", replay ? "OK:20:true" : "INSUFFICIENT_BALANCE");
            assertThat(balanceOf(userId)).isEqualTo(20L);
            assertThat(ledgerOf(userId)).containsExactly("ADMIN_REVOKE:-80");
            assertThat(actionsOf(userId)).hasSize(1);
        } finally {
            executor.shutdownNow();
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM wallet_adjustment_requests WHERE admin_id = ?", adminId);
            jdbcTemplate.update("DELETE FROM currency_ledger WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", adminId);
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?)", userId, adminId);
        }
    }

    @Test
    @DisplayName("같은 요청 번호로 다시 지급해도 한 번만 반영하고, 수량을 바꾸면 409로 거절한다")
    void repeatedGrant() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(30);
        UUID requestId = UUID.randomUUID();

        for (int i = 0; i < 2; i++) {
            grantWithRequestId(adminId, userId, 70, requestId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.balance").value(100))
                    .andExpect(jsonPath("$.replayed").value(i > 0));
        }
        grantWithRequestId(adminId, userId, 10, requestId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        assertThat(balanceOf(userId)).isEqualTo(100L);
        assertThat(ledgerOf(userId)).containsExactly("ADMIN_GRANT:70");
        assertThat(actionsOf(userId)).hasSize(1);
    }

    private ResultActions grantWithRequestId(long adminId, long userId, long amount, UUID requestId) throws Exception {
        return mockMvc.perform(post("/api/admin/members/{id}/wallet/grant", userId)
                .with(loggedInAs(adminId, Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount":%d,"reason":"보상","requestId":"%s"}
                        """.formatted(amount, requestId)));
    }

    // ---------------------------------------------------------------- 도우미

    private ResultActions adjust(String action, long adminId, long userId, long amount, String reason)
            throws Exception {
        return mockMvc.perform(post("/api/admin/members/{id}/wallet/" + action, userId)
                .with(loggedInAs(adminId, Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + ",\"reason\":\"" + reason + "\"}"));
    }

    // @WithAuthUser는 회원 번호를 고정값으로만 받아서, 테스트에서 만든 회원으로 로그인할 때는 이것을 쓴다.
    private static RequestPostProcessor loggedInAs(long userId, Role role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, role), null, List.of(new SimpleGrantedAuthority(role.authority()))));
    }

    private void insertAdminGrantLedger(long userId, Long adminActionId) {
        jdbcTemplate.update(
                "INSERT INTO currency_ledger (user_id, amount, reason, admin_action_id, created_at, updated_at)"
                        + " VALUES (?, 10, 'ADMIN_GRANT', ?, now(), now())",
                userId,
                adminActionId);
    }

    // 회원은 제약이 가장 적은 "구글로만 가입한 회원" 모양 (이메일·비밀번호 없음).
    private long insertUser(String role) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "지급" + SEQ.incrementAndGet(),
                role);
    }

    private long insertUserWithBalance(long balance) {
        long userId = insertUser("USER");
        jdbcTemplate.update(
                "INSERT INTO wallets (user_id, balance, created_at, updated_at) VALUES (?, ?, now(), now())",
                userId,
                balance);
        return userId;
    }

    private long balanceOf(long userId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForObject("SELECT balance FROM wallets WHERE user_id = ?", Long.class, userId);
    }

    private List<String> ledgerOf(long userId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForList(
                "SELECT reason || ':' || amount FROM currency_ledger WHERE user_id = ? ORDER BY id",
                String.class,
                userId);
    }

    private List<String> actionsOf(long userId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForList(
                "SELECT action_type || ':' || admin_id || ':' || reason FROM admin_actions"
                        + " WHERE target_type = 'USER' AND target_id = ? ORDER BY id",
                String.class,
                userId);
    }

    /** 이 회원의 지급·회수 내역이 모두 같은 회원을 대상으로 한 조치 이력과 이어져 있는지. */
    private boolean ledgerLinkedToAction(long userId) {
        flushIfInTransaction();
        Long unlinked = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM currency_ledger l"
                        + " LEFT JOIN admin_actions a ON a.id = l.admin_action_id"
                        + " AND a.target_type = 'USER' AND a.target_id = l.user_id"
                        + " WHERE l.user_id = ? AND a.id IS NULL",
                Long.class,
                userId);
        return unlinked == 0;
    }

    // 요청이 테스트 트랜잭션 안에서 돌아 잔액 변경이 아직 DB에 없을 수 있어, JDBC로 읽기 전에 내보낸다.
    private void flushIfInTransaction() {
        if (entityManager.isJoinedToTransaction()) {
            entityManager.flush();
        }
    }
}
