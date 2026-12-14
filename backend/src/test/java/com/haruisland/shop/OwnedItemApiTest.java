package com.haruisland.shop;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

/** 내 아이템 목록 (GET /api/me/items). 테스트마다 롤백한다. */
@IntegrationTest
@Transactional
class OwnedItemApiTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("내가 가진 아이템을 최근에 산 것부터 보여 주고, 판매를 끝낸 아이템도 보여 준다")
    void listsMyItemsNewestFirst() throws Exception {
        long userId = insertUser();
        long retiredId = insertRetiredTheme();
        insertUserItem(userId, themeId("sunset"));
        insertUserItem(userId, themeId("night"));
        insertUserItem(userId, retiredId);

        mockMvc.perform(get("/api/me/items").with(loggedInAs(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].assetKey", contains("retired", "night", "sunset")))
                .andExpect(jsonPath("$.items[0].itemId").value(retiredId))
                .andExpect(jsonPath("$.items[2].itemId").value(themeId("sunset")))
                .andExpect(jsonPath("$.items[2].name").value("노을"))
                .andExpect(jsonPath("$.items[2].type").value("THEME"))
                .andExpect(jsonPath("$.items[2].purchasedAt", notNullValue()))
                // 이미 산 물건이라 가격은 주지 않는다.
                .andExpect(jsonPath("$.items[2].price").doesNotExist());
    }

    @Test
    @DisplayName("다른 회원의 아이템은 내 목록에 나오지 않는다")
    void showsOnlyMine() throws Exception {
        long userId = insertUser();
        long otherUserId = insertUser();
        insertUserItem(userId, themeId("sunset"));
        insertUserItem(otherUserId, themeId("night"));

        mockMvc.perform(get("/api/me/items").with(loggedInAs(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].assetKey", contains("sunset")));
    }

    @Test
    @DisplayName("가진 아이템이 없으면 빈 목록이다")
    void emptyWhenNothingOwned() throws Exception {
        mockMvc.perform(get("/api/me/items").with(loggedInAs(insertUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", empty()));
    }

    @Test
    @DisplayName("로그인하지 않으면 내 아이템을 볼 수 없다")
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/me/items")).andExpect(status().isUnauthorized());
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

    private long insertRetiredTheme() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO items (name, type, price, asset_key, on_sale, created_at, updated_at)"
                        + " VALUES ('판매 끝난 테마', 'THEME', 80, 'retired', FALSE, now(), now()) RETURNING id",
                Long.class);
    }

    private void insertUserItem(long userId, long itemId) {
        jdbcTemplate.update(
                "INSERT INTO user_items (user_id, item_id, created_at, updated_at) VALUES (?, ?, now(), now())",
                userId,
                itemId);
    }

    // 가입 API를 거치지 않고 회원 행을 직접 넣는다. 제약이 가장 적은 "구글로만 가입한 회원" 모양 (이메일·비밀번호 없음).
    private long insertUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "보유" + NICKNAMES.incrementAndGet());
    }
}
