package com.haruisland.island;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * 섬 테마 적용 (specs/shop.md "섬 테마 적용").
 *
 * <p>회원과 섬은 id를 정해서 SQL로 넣고 테스트마다 되돌린다. presence 채널로 보내는 일은 실시간 기능이 커밋 뒤에 하므로, 여기서는 이벤트만 본다.
 */
@IntegrationTest
@Transactional
@RecordApplicationEvents
class IslandThemeApiTest {

    static final long OWNER = 7801;
    static final long MEMBER = 7802;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ApplicationEvents events;

    long island;
    long sunset;
    long night;

    @BeforeEach
    void setUp() {
        island = insertUserWithIsland(OWNER, "테마섬장");
        insertUserWithIsland(MEMBER, "테마섬원");
        insertMember(island, MEMBER, "MEMBER");
        sunset = themeId("sunset");
        night = themeId("night");
        insertUserItem(OWNER, sunset);
    }

    @Test
    @DisplayName("섬장이 가진 테마를 적용하면 섬 정보와 섬 목록에 테마 이름까지 보이고 이벤트가 나간다")
    void applyOwnedTheme() throws Exception {
        applyTheme(OWNER, sunset).andExpect(status().isNoContent());

        as(MEMBER, get("/api/islands/" + island))
                .andExpect(jsonPath("$.themeItemId").value(sunset))
                .andExpect(jsonPath("$.theme").value("sunset"));
        as(OWNER, get("/api/islands/me"))
                .andExpect(jsonPath("$.items[0].islandId").value(island))
                .andExpect(jsonPath("$.items[0].theme").value("sunset"));
        // 섬원의 목록에서는 자기 섬이 먼저, 테마를 적용한 이 섬이 다음이다.
        as(MEMBER, get("/api/islands/me"))
                .andExpect(jsonPath("$.items[0].theme").isEmpty())
                .andExpect(jsonPath("$.items[1].islandId").value(island))
                .andExpect(jsonPath("$.items[1].theme").value("sunset"));
        assertThat(events.stream(IslandThemeChangedEvent.class))
                .containsExactly(new IslandThemeChangedEvent(island, sunset, "sunset"));
    }

    @Test
    @DisplayName("null을 보내면 기본 테마로 돌아간다")
    void backToDefault() throws Exception {
        applyTheme(OWNER, sunset).andExpect(status().isNoContent());

        applyTheme(OWNER, null).andExpect(status().isNoContent());

        as(OWNER, get("/api/islands/" + island))
                .andExpect(jsonPath("$.themeItemId").isEmpty())
                .andExpect(jsonPath("$.theme").isEmpty());
        as(OWNER, get("/api/islands/me")).andExpect(jsonPath("$.items[0].theme").isEmpty());
        assertThat(events.stream(IslandThemeChangedEvent.class))
                .containsExactly(
                        new IslandThemeChangedEvent(island, sunset, "sunset"),
                        new IslandThemeChangedEvent(island, null, null));
    }

    @Test
    @DisplayName("이미 적용한 테마를 다시 보내면 이벤트를 또 보내지 않는다")
    void sameThemeIsNoop() throws Exception {
        applyTheme(OWNER, sunset).andExpect(status().isNoContent());
        applyTheme(OWNER, sunset).andExpect(status().isNoContent());

        assertThat(events.stream(IslandThemeChangedEvent.class)).hasSize(1);
    }

    @Test
    @DisplayName("갖지 않은 테마는 404, 섬장이 아니면 403")
    void rejects() throws Exception {
        expectError(applyTheme(OWNER, night), 404, "NOT_FOUND");
        expectError(applyTheme(MEMBER, sunset), 403, "NOT_ISLAND_OWNER");
        expectError(applyTheme(OWNER, sunset, island + 100000), 403, "NOT_ISLAND_OWNER");

        as(OWNER, get("/api/islands/" + island))
                .andExpect(jsonPath("$.themeItemId").isEmpty());
        assertThat(events.stream(IslandThemeChangedEvent.class)).isEmpty();
    }

    // ---------------------------------------------------------------- 도우미

    private ResultActions applyTheme(long userId, Long itemId) throws Exception {
        return applyTheme(userId, itemId, island);
    }

    private ResultActions applyTheme(long userId, Long itemId, long islandId) throws Exception {
        return as(
                userId,
                put("/api/islands/" + islandId + "/theme")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemId\": " + itemId + "}"));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        var auth = UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority())));
        return mockMvc.perform(request.with(authentication(auth)));
    }

    private static void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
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

    /** 회원과 그 회원의 내 섬을 넣고 섬 id를 돌려준다. */
    private long insertUserWithIsland(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
        Long islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, ?, now(), now()) RETURNING id",
                Long.class,
                id,
                nickname + "의 섬");
        insertMember(islandId, id, "OWNER");
        return islandId;
    }

    private void insertMember(long islandId, long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, now(), now())",
                islandId,
                userId,
                role);
    }
}
