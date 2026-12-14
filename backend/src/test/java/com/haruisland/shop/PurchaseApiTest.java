package com.haruisland.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.service.PurchaseService;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 재화로 아이템 사기와 내 지갑 조회. 처음 판매하는 섬 테마(노을 sunset, 밤바다 night, 각 50조개)로 확인한다.
 *
 * <p>테스트마다 롤백한다. 지갑은 JPA를 거치지 않고 SQL로 넣는다: 같은 트랜잭션에서 JPA로 만든 지갑이 남아 있으면, 구매가 잠그며 다시 읽을 때
 * 잔액을 바꾼 SQL 대신 처음 만든 값(0)을 보게 된다.
 */
@IntegrationTest
@Transactional
class PurchaseApiTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PurchaseService purchaseService;

    @Autowired
    PlatformTransactionManager transactionManager;

    // 테스트 전체가 한 트랜잭션이라, 구매가 바꾼 값은 SQL로 확인하기 전에 DB로 보내야 보인다 (실제 요청은 끝날 때 커밋된다).
    @Autowired
    EntityManager entityManager;

    @Test
    @DisplayName("재화가 충분하면 사고, 잔액 차감·구매 내역·보유가 함께 남는다")
    void purchase() throws Exception {
        long userId = insertUserWithBalance(100);
        long sunsetId = themeId("sunset");

        mockMvc.perform(post("/api/shop/items/{itemId}/purchase", sunsetId)
                        .param("expectedPrice", "50")
                        .with(loggedInAs(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemId").value(sunsetId))
                .andExpect(jsonPath("$.balance").value(50));

        assertThat(balanceOf(userId)).isEqualTo(50L);
        assertThat(jdbcTemplate.queryForMap(
                        "SELECT amount, reason, item_id FROM currency_ledger WHERE user_id = ?", userId))
                .containsEntry("amount", -50L)
                .containsEntry("reason", "PURCHASE")
                .containsEntry("item_id", sunsetId);
        assertThat(ownedItemIds(userId)).containsExactly(sunsetId);

        mockMvc.perform(get("/api/me/wallet").with(loggedInAs(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(50))
                .andExpect(jsonPath("$.recentEntries[0].amount").value(-50))
                .andExpect(jsonPath("$.recentEntries[0].reason").value("PURCHASE"))
                .andExpect(jsonPath("$.recentEntries[0].itemId").value(sunsetId));
        mockMvc.perform(get("/api/shop/items").with(loggedInAs(userId)))
                .andExpect(jsonPath("$.items[?(@.assetKey == 'sunset')].owned").value(true));
    }

    @Test
    @DisplayName("확인한 가격이 현재 가격과 다르면 재화를 차감하지 않는다")
    void rejectsChangedPrice() throws Exception {
        long userId = insertUserWithBalance(100);
        long sunsetId = themeId("sunset");

        mockMvc.perform(post("/api/shop/items/{itemId}/purchase", sunsetId)
                        .param("expectedPrice", "40")
                        .with(loggedInAs(userId)))
                .andExpect(status().isConflict());

        assertThat(balanceOf(userId)).isEqualTo(100L);
        assertThat(ownedItemIds(userId)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM currency_ledger WHERE user_id = ? AND reason = 'PURCHASE'",
                        Integer.class,
                        userId))
                .isZero();
    }

    @Test
    @DisplayName("재화가 모자라면 INSUFFICIENT_BALANCE이고 아무것도 바뀌지 않는다")
    void insufficientBalance() throws Exception {
        long userId = insertUserWithBalance(30);

        mockMvc.perform(post("/api/shop/items/{itemId}/purchase", themeId("sunset"))
                        .with(loggedInAs(userId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));

        assertThat(balanceOf(userId)).isEqualTo(30L);
        assertThat(ownedItemIds(userId)).isEmpty();
        assertThat(ledgerCount(userId)).isZero();
    }

    @Test
    @DisplayName("이미 가진 아이템은 다시 살 수 없고 재화도 빠지지 않는다")
    void alreadyOwned() throws Exception {
        long userId = insertUserWithBalance(100);
        long sunsetId = themeId("sunset");
        mockMvc.perform(post("/api/shop/items/{itemId}/purchase", sunsetId).with(loggedInAs(userId)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/shop/items/{itemId}/purchase", sunsetId).with(loggedInAs(userId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_ALREADY_OWNED"));

        assertThat(balanceOf(userId)).isEqualTo(50L);
        assertThat(ledgerCount(userId)).isOne();
    }

    @Test
    @DisplayName("없거나 판매를 끝낸 아이템은 NOT_FOUND다")
    void notOnSale() throws Exception {
        long userId = insertUserWithBalance(100);
        long retiredId = jdbcTemplate.queryForObject(
                "INSERT INTO items (name, type, price, asset_key, on_sale, created_at, updated_at)"
                        + " VALUES ('판매 끝난 테마', 'THEME', 10, 'retired', FALSE, now(), now()) RETURNING id",
                Long.class);

        mockMvc.perform(post("/api/shop/items/{itemId}/purchase", retiredId).with(loggedInAs(userId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post("/api/shop/items/{itemId}/purchase", Long.MAX_VALUE)
                        .with(loggedInAs(userId)))
                .andExpect(status().isNotFound());

        assertThat(balanceOf(userId)).isEqualTo(100L);
    }

    @Test
    @DisplayName("로그인하지 않으면 살 수 없고 지갑도 볼 수 없다")
    void requiresLogin() throws Exception {
        mockMvc.perform(post("/api/shop/items/{itemId}/purchase", themeId("sunset")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/me/wallet")).andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("두 탭에서 동시에 사도 지갑 잠금 때문에 하나만 성공하고 잔액이 음수가 되지 않는다")
    void concurrentPurchases() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        // 테마 하나 값(50)만 있는 회원이 두 테마를 동시에 산다.
        long userId = tx.execute(status -> insertUserWithBalance(50));
        List<Long> themeIds = List.of(themeId("sunset"), themeId("night"));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> results = new ArrayList<>();
            for (Long itemId : themeIds) {
                Callable<String> buy = () -> {
                    ready.countDown();
                    start.await();
                    try {
                        purchaseService.purchase(userId, itemId, null);
                        return "OK";
                    } catch (BusinessException e) {
                        return e.getErrorCode().code();
                    }
                };
                results.add(executor.submit(buy));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get(10, TimeUnit.SECONDS));
            }

            assertThat(outcomes).containsExactlyInAnyOrder("OK", ShopErrorCode.INSUFFICIENT_BALANCE.code());
            assertThat(balanceOf(userId)).isZero();
            assertThat(ownedItemIds(userId)).hasSize(1);
            assertThat(ledgerCount(userId)).isOne();
        } finally {
            executor.shutdownNow();
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM currency_ledger WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM user_items WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    // @WithAuthUser는 회원 번호를 고정값으로만 받아서, 테스트에서 만든 회원으로 로그인할 때는 이것을 쓴다.
    private static RequestPostProcessor loggedInAs(long userId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority()))));
    }

    private long themeId(String assetKey) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM items WHERE type = 'THEME' AND asset_key = ?", Long.class, assetKey);
    }

    private long balanceOf(long userId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForObject("SELECT balance FROM wallets WHERE user_id = ?", Long.class, userId);
    }

    private List<Long> ownedItemIds(long userId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForList("SELECT item_id FROM user_items WHERE user_id = ?", Long.class, userId);
    }

    private long ledgerCount(long userId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM currency_ledger WHERE user_id = ?", Long.class, userId);
    }

    // 충전 기능이 아직 없어서 잔액을 SQL로 넣는다. 회원은 제약이 가장 적은 "구글로만 가입한 회원" 모양 (이메일·비밀번호 없음).
    private long insertUserWithBalance(long balance) {
        long userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "구매" + NICKNAMES.incrementAndGet());
        jdbcTemplate.update(
                "INSERT INTO wallets (user_id, balance, created_at, updated_at) VALUES (?, ?, now(), now())",
                userId,
                balance);
        return userId;
    }

    private void flushIfInTransaction() {
        if (entityManager.isJoinedToTransaction()) {
            entityManager.flush();
        }
    }
}
