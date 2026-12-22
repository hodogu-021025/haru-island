package com.haruisland.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.AvatarCatalog;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.shop.domain.DrawType;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.dto.DrawResponse;
import com.haruisland.shop.service.AvatarDrawService;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 캐릭터·펫 뽑기 (specs/shop.md "캐릭터·펫 뽑기"). 테스트마다 롤백한다. 지갑을 SQL로 넣는 이유는 {@link PurchaseApiTest}와 같다. */
@IntegrationTest
@Transactional
class AvatarDrawApiTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();
    private static final long PRICE = AvatarDrawService.PRICE;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    AvatarDrawService avatarDrawService;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    EntityManager entityManager;

    @Test
    @DisplayName("뽑으면 하나가 나오고, 잔액 차감·뽑기 내역·보유가 함께 남는다")
    void draws() throws Exception {
        long userId = insertUserWithBalance(100);

        draw(userId, "CHARACTER", PRICE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("CHARACTER"))
                .andExpect(jsonPath("$.name").isNotEmpty())
                .andExpect(jsonPath("$.balance").value(70));

        List<Long> owned = ownedItemIds(userId);
        assertThat(owned).hasSize(1);
        assertThat(balanceOf(userId)).isEqualTo(70L);
        assertThat(jdbcTemplate.queryForMap(
                        "SELECT amount, reason, item_id FROM currency_ledger WHERE user_id = ?", userId))
                .containsEntry("amount", -PRICE)
                .containsEntry("reason", "DRAW")
                .containsEntry("item_id", owned.getFirst());
        mockMvc.perform(get("/api/shop/draws").with(loggedInAs(userId)))
                .andExpect(jsonPath(
                        "$.items[?(@.owned == true)].itemId",
                        hasItem(owned.getFirst().intValue())))
                .andExpect(jsonPath("$.items[?(@.owned == true)]", hasSize(1)));
    }

    @Test
    @DisplayName("목록에는 기본 캐릭터를 뺀 캐릭터와 모든 펫이 나오고, 상점 아이템 목록에는 나오지 않는다")
    void listsEveryModelExceptFreeOnes() throws Exception {
        long userId = insertUserWithBalance(0);

        mockMvc.perform(get("/api/shop/draws").with(loggedInAs(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(PRICE))
                .andExpect(jsonPath("$.items", hasSize(18 + 24)))
                .andExpect(jsonPath("$.items[?(@.owned == true)]", hasSize(0)));
        mockMvc.perform(get("/api/shop/items").with(loggedInAs(userId)))
                .andExpect(jsonPath("$.items[*].type", not(hasItem("CHARACTER"))))
                .andExpect(jsonPath("$.items[*].type", not(hasItem("PET"))));

        // 아바타 목록(코드)과 뽑기 아이템(마이그레이션)이 어긋나면 뽑을 수 없는 모델이나 쓸 수 없는 아이템이 생긴다.
        Set<String> drawableCharacters = new HashSet<>(AvatarCatalog.CHARACTERS);
        drawableCharacters.removeAll(AvatarCatalog.FREE_CHARACTERS);
        assertThat(assetKeys("CHARACTER")).isEqualTo(drawableCharacters);
        assertThat(assetKeys("PET")).isEqualTo(Set.copyOf(AvatarCatalog.PETS));
        assertThat(jdbcTemplate.queryForList(
                        "SELECT DISTINCT price FROM items WHERE type IN ('CHARACTER', 'PET')", Long.class))
                .containsExactly(PRICE);
    }

    @Test
    @DisplayName("가진 것은 다시 나오지 않아 남은 수만큼 뽑으면 모두 모으고, 그 뒤에는 DRAW_COMPLETED이고 재화가 빠지지 않는다")
    void neverDrawsOwnedAndCompletes() throws Exception {
        long userId = insertUserWithBalance(PRICE * 19);

        Set<String> drawn = new HashSet<>();
        for (int i = 0; i < 18; i++) {
            DrawResponse result = avatarDrawService.draw(userId, DrawType.CHARACTER, PRICE);
            drawn.add(result.assetKey());
        }

        assertThat(drawn).isEqualTo(assetKeys("CHARACTER"));
        draw(userId, "CHARACTER", PRICE)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DRAW_COMPLETED"));
        assertThat(balanceOf(userId)).isEqualTo(PRICE);
        // 캐릭터를 다 모아도 펫은 뽑을 수 있다.
        draw(userId, "PET", PRICE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("PET"))
                .andExpect(jsonPath("$.balance").value(0));
    }

    @Test
    @DisplayName("재화가 모자라거나 확인한 가격이 다르면 뽑지 않고 아무것도 바뀌지 않는다")
    void rejectsWithoutChange() throws Exception {
        long poor = insertUserWithBalance(PRICE - 1);
        long rich = insertUserWithBalance(100);

        draw(poor, "PET", PRICE)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));
        draw(rich, "PET", PRICE - 10)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        assertThat(balanceOf(poor)).isEqualTo(PRICE - 1);
        assertThat(balanceOf(rich)).isEqualTo(100L);
        assertThat(ownedItemIds(poor)).isEmpty();
        assertThat(ownedItemIds(rich)).isEmpty();
        assertThat(ledgerCount(poor) + ledgerCount(rich)).isZero();
    }

    @Test
    @DisplayName("종류나 가격이 빠지거나 없는 종류면 400, 로그인하지 않으면 401")
    void rejectsInvalidRequests() throws Exception {
        long userId = insertUserWithBalance(100);

        post(userId, "{\"expectedPrice\":30}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].message").value("뽑을 종류를 골라 주세요"));
        post(userId, "{\"type\":\"PET\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].message").value("가격을 확인해 주세요"));
        post(userId, "{\"type\":\"THEME\",\"expectedPrice\":30}").andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/shop/draws")).andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/shop/draws")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"PET\",\"expectedPrice\":30}"))
                .andExpect(status().isUnauthorized());
        assertThat(balanceOf(userId)).isEqualTo(100L);
    }

    @Test
    @DisplayName("DB 제약: 뽑기 내역에는 무엇이 나왔는지 있어야 한다")
    void drawLedgerNeedsItem() {
        long userId = insertUserWithBalance(100);

        assertThatThrownBy(() -> jdbcTemplate.update(
                        "INSERT INTO currency_ledger (user_id, amount, reason, created_at, updated_at)"
                                + " VALUES (?, -30, 'DRAW', now(), now())",
                        userId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_currency_ledger_draw_item");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("동시에 눌러도 지갑 잠금 때문에 낼 수 있는 만큼만 뽑히고 같은 것이 두 번 나오지 않는다")
    void concurrentDraws() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        // 두 번 뽑을 만큼만 있는 회원이 네 번 동시에 누른다.
        long userId = tx.execute(status -> insertUserWithBalance(PRICE * 2));
        ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            CountDownLatch ready = new CountDownLatch(4);
            CountDownLatch start = new CountDownLatch(1);
            Callable<String> press = () -> {
                ready.countDown();
                start.await();
                try {
                    avatarDrawService.draw(userId, DrawType.PET, PRICE);
                    return "OK";
                } catch (BusinessException e) {
                    return e.getErrorCode().code();
                }
            };
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                results.add(executor.submit(press));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get(10, TimeUnit.SECONDS));
            }

            String poor = ShopErrorCode.INSUFFICIENT_BALANCE.code();
            assertThat(outcomes).containsExactlyInAnyOrder("OK", "OK", poor, poor);
            assertThat(balanceOf(userId)).isZero();
            assertThat(ownedItemIds(userId)).hasSize(2).doesNotHaveDuplicates();
            assertThat(ledgerCount(userId)).isEqualTo(2);
        } finally {
            executor.shutdownNow();
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM currency_ledger WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM user_items WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    private ResultActions draw(long userId, String type, long expectedPrice) throws Exception {
        return post(userId, "{\"type\":\"" + type + "\",\"expectedPrice\":" + expectedPrice + "}");
    }

    private ResultActions post(long userId, String body) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/shop/draws")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(loggedInAs(userId)));
    }

    private Set<String> assetKeys(String type) {
        return jdbcTemplate.queryForList("SELECT asset_key FROM items WHERE type = ?", String.class, type).stream()
                .collect(Collectors.toSet());
    }

    // @WithAuthUser는 회원 번호를 고정값으로만 받아서, 테스트에서 만든 회원으로 로그인할 때는 이것을 쓴다.
    private static RequestPostProcessor loggedInAs(long userId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority()))));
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

    // 잔액은 SQL로 넣는다. 회원은 제약이 가장 적은 "구글로만 가입한 회원" 모양 (이메일·비밀번호 없음).
    private long insertUserWithBalance(long balance) {
        long userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "뽑기" + NICKNAMES.incrementAndGet());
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
