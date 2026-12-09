package com.haruisland.shop;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.support.IntegrationTest;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 섬 기능이 부르는 테마 확인: 적용 전에 가진 테마인지({@link ShopFacade#ownsTheme}), 섬을 보여 줄 때 테마 이름({@link ShopFacade#themeName}).
 * 테스트마다 롤백한다.
 */
@IntegrationTest
@Transactional
class ThemeOwnershipTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    ShopFacade shopFacade;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("산 테마는 true, 사지 않은 테마는 false다")
    void boughtThemeOnly() {
        long userId = insertUser();
        insertUserItem(userId, themeId("sunset"));

        assertThat(shopFacade.ownsTheme(userId, themeId("sunset"))).isTrue();
        assertThat(shopFacade.ownsTheme(userId, themeId("night"))).isFalse();
    }

    @Test
    @DisplayName("기본 테마(null)는 아무것도 사지 않았어도 true다")
    void defaultThemeIsAlwaysAllowed() {
        assertThat(shopFacade.ownsTheme(insertUser(), null)).isTrue();
    }

    @Test
    @DisplayName("다른 회원이 산 테마는 내 것이 아니다")
    void othersThemeIsNotMine() {
        long userId = insertUser();
        long otherUserId = insertUser();
        insertUserItem(otherUserId, themeId("sunset"));

        assertThat(shopFacade.ownsTheme(userId, themeId("sunset"))).isFalse();
    }

    @Test
    @DisplayName("판매를 끝낸 테마도 이미 샀으면 true다")
    void retiredThemeStillOwned() {
        long userId = insertUser();
        long retiredId = insertItem("THEME", "retired", false);
        insertUserItem(userId, retiredId);

        assertThat(shopFacade.ownsTheme(userId, retiredId)).isTrue();
    }

    @Test
    @DisplayName("테마가 아닌 아이템은 가졌어도 false다")
    void nonThemeItemIsNotATheme() {
        long userId = insertUser();
        long hatId = insertItem("AVATAR", "hat", true);
        insertUserItem(userId, hatId);

        assertThat(shopFacade.ownsTheme(userId, hatId)).isFalse();
    }

    @Test
    @DisplayName("없는 아이템 id는 예외 없이 false다")
    void unknownItemIsFalse() {
        long missingId = jdbcTemplate.queryForObject("SELECT COALESCE(MAX(id), 0) + 1000 FROM items", Long.class);

        assertThat(shopFacade.ownsTheme(insertUser(), missingId)).isFalse();
    }

    @Test
    @DisplayName("테마 이름은 asset_key이고, 판매를 끝낸 테마도 이름을 준다")
    void themeNameIsAssetKey() {
        long retiredId = insertItem("THEME", "retired", false);

        assertThat(shopFacade.themeName(themeId("sunset"))).isEqualTo("sunset");
        assertThat(shopFacade.themeName(themeId("night"))).isEqualTo("night");
        assertThat(shopFacade.themeName(retiredId)).isEqualTo("retired");
    }

    @Test
    @DisplayName("기본 테마(null), 테마가 아닌 아이템, 없는 아이템은 테마 이름이 null이다")
    void themeNameIsNullOtherwise() {
        long hatId = insertItem("AVATAR", "hat", true);
        long missingId = jdbcTemplate.queryForObject("SELECT COALESCE(MAX(id), 0) + 1000 FROM items", Long.class);

        assertThat(shopFacade.themeName(null)).isNull();
        assertThat(shopFacade.themeName(hatId)).isNull();
        assertThat(shopFacade.themeName(missingId)).isNull();
    }

    private long themeId(String assetKey) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM items WHERE type = 'THEME' AND asset_key = ?", Long.class, assetKey);
    }

    private long insertItem(String type, String assetKey, boolean onSale) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO items (name, type, price, asset_key, on_sale, created_at, updated_at)"
                        + " VALUES ('시험 아이템', ?, 80, ?, ?, now(), now()) RETURNING id",
                Long.class,
                type,
                assetKey,
                onSale);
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
                "테마" + NICKNAMES.incrementAndGet());
    }
}
