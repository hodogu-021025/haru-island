package com.haruisland.shop;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

/** 상점 진열대(패키지·아이템 목록)와 상점 테이블의 DB 제약. 테스트마다 롤백한다. */
@IntegrationTest
@Transactional
class ShopCatalogApiTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @WithAuthUser
    @DisplayName("패키지 목록은 처음 넣은 '조개 100개 = 1,000원'을 포함하고, 판매하지 않는 패키지는 빼고 보여 준다")
    void listPackages() throws Exception {
        jdbcTemplate.update(
                "INSERT INTO currency_packages (name, currency_amount, price, on_sale, created_at, updated_at)"
                        + " VALUES ('판매 끝난 패키지', 500, 4000, FALSE, now(), now())");

        mockMvc.perform(get("/api/shop/packages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.name == '조개 100개')].currencyAmount")
                        .value(100))
                .andExpect(jsonPath("$.items[?(@.name == '조개 100개')].price").value(1000))
                .andExpect(jsonPath("$.items[*].name", not(hasItem("판매 끝난 패키지"))));
    }

    @Test
    @DisplayName("아이템 목록은 판매 중인 테마를 보여 주고, 내가 가진 것만 owned가 true다")
    void listItemsMarksOwned() throws Exception {
        long userId = insertUser();
        long otherUserId = insertUser();
        insertUserItem(userId, themeId("sunset"));
        insertUserItem(otherUserId, themeId("night"));
        jdbcTemplate.update("INSERT INTO items (name, type, price, asset_key, on_sale, created_at, updated_at)"
                + " VALUES ('판매 끝난 테마', 'THEME', 80, 'retired', FALSE, now(), now())");

        mockMvc.perform(get("/api/shop/items").with(loggedInAs(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.assetKey == 'sunset')].name").value("노을"))
                .andExpect(jsonPath("$.items[?(@.assetKey == 'sunset')].type").value("THEME"))
                .andExpect(jsonPath("$.items[?(@.assetKey == 'sunset')].price").value(50))
                .andExpect(jsonPath("$.items[?(@.assetKey == 'sunset')].owned").value(true))
                // 다른 회원이 가진 아이템은 내 목록에서 owned가 아니다.
                .andExpect(jsonPath("$.items[?(@.assetKey == 'night')].owned", contains(false)))
                .andExpect(jsonPath("$.items[*].assetKey", not(hasItem("retired"))));
    }

    @Test
    @DisplayName("로그인하지 않으면 상점 목록을 볼 수 없다")
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/shop/packages")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/shop/items")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("DB가 같은 아이템을 두 번 갖는 것을 막는다")
    void noDuplicateOwnership() {
        long userId = insertUser();
        long sunsetId = themeId("sunset");
        insertUserItem(userId, sunsetId);

        assertThatThrownBy(() -> insertUserItem(userId, sunsetId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_user_items_user_id_item_id");
    }

    @Test
    @DisplayName("DB가 정해진 종류(THEME, AVATAR, ISLAND)가 아닌 아이템을 막는다")
    void itemTypeCheck() {
        assertThatThrownBy(() -> insertItem("PET", 50))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_items_type");
    }

    @Test
    @DisplayName("DB가 가격이 0 이하인 아이템을 막는다")
    void itemPriceMustBePositive() {
        assertThatThrownBy(() -> insertItem("THEME", 0))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_items_price");
    }

    @Test
    @DisplayName("DB가 같은 종류에서 같은 테마 이름을 두 번 파는 것을 막는다")
    void noDuplicateAssetKey() {
        assertThatThrownBy(() ->
                        jdbcTemplate.update("INSERT INTO items (name, type, price, asset_key, created_at, updated_at)"
                                + " VALUES ('노을 2', 'THEME', 50, 'sunset', now(), now())"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_items_type_asset_key");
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

    private void insertUserItem(long userId, long itemId) {
        jdbcTemplate.update(
                "INSERT INTO user_items (user_id, item_id, created_at, updated_at) VALUES (?, ?, now(), now())",
                userId,
                itemId);
    }

    private void insertItem(String type, long price) {
        jdbcTemplate.update(
                "INSERT INTO items (name, type, price, asset_key, created_at, updated_at)"
                        + " VALUES ('시험', ?, ?, 'test-asset', now(), now())",
                type,
                price);
    }

    // 가입 API를 거치지 않고 회원 행을 직접 넣는다. 제약이 가장 적은 "구글로만 가입한 회원" 모양 (이메일·비밀번호 없음).
    private long insertUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "진열" + NICKNAMES.incrementAndGet());
    }
}
