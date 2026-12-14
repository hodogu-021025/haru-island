package com.haruisland.island;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 섬 API (specs/island.md).
 *
 * <p>회원은 @WithAuthUser에 쓸 수 있게 id를 정해서 SQL로 넣는다. 테스트마다 끝나면 되돌린다.
 */
@IntegrationTest
@Transactional
class IslandApiTest {

    static final long OWNER = 8801;
    static final long MEMBER = 8802;
    static final long ALONE = 8803;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    Long ownersIslandId;
    Long membersIslandId;

    @BeforeEach
    void createIslands() {
        insertUser(OWNER, "섬장");
        insertUser(MEMBER, "섬원");
        insertUser(ALONE, "혼자");
        ownersIslandId = insertIsland(OWNER, "섬장의 섬");
        membersIslandId = insertIsland(MEMBER, "섬원의 섬");
        insertIsland(ALONE, "혼자의 섬");
        insertMember(ownersIslandId, MEMBER, "MEMBER");
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("내 섬과 초대받은 섬을 돌려주고, 내 섬이 먼저 온다")
    void myIslandsWithInvitedIsland() throws Exception {
        mockMvc.perform(get("/api/islands/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].islandId").value(membersIslandId))
                .andExpect(jsonPath("$.items[0].name").value("섬원의 섬"))
                .andExpect(jsonPath("$.items[0].role").value("OWNER"))
                .andExpect(jsonPath("$.items[1].islandId").value(ownersIslandId))
                .andExpect(jsonPath("$.items[1].name").value("섬장의 섬"))
                .andExpect(jsonPath("$.items[1].role").value("MEMBER"))
                .andExpect(jsonPath("$.items[0].theme").isEmpty())
                .andExpect(jsonPath("$.items[0].length()").value(4));
    }

    @Test
    @WithAuthUser(userId = OWNER)
    @DisplayName("섬원이 있어도 섬장에게는 내 섬 하나만 보인다")
    void ownerSeesOnlyOwnIsland() throws Exception {
        mockMvc.perform(get("/api/islands/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].islandId").value(ownersIslandId))
                .andExpect(jsonPath("$.items[0].role").value("OWNER"));
    }

    @Test
    @WithAuthUser(userId = ALONE)
    @DisplayName("다른 사람의 섬은 보이지 않는다")
    void doesNotShowOthersIslands() throws Exception {
        mockMvc.perform(get("/api/islands/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("혼자의 섬"));
    }

    @Test
    @DisplayName("로그인하지 않으면 401")
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/islands/me")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- 섬 정보

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("섬원은 섬 정보와 멤버 목록을 볼 수 있고, 섬장이 먼저 온다")
    void islandDetail() throws Exception {
        mockMvc.perform(get("/api/islands/" + ownersIslandId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.islandId").value(ownersIslandId))
                .andExpect(jsonPath("$.name").value("섬장의 섬"))
                .andExpect(jsonPath("$.themeItemId").value(nullValue()))
                .andExpect(jsonPath("$.theme").value(nullValue()))
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[0].userId").value(OWNER))
                .andExpect(jsonPath("$.members[0].nickname").value("섬장"))
                .andExpect(jsonPath("$.members[0].role").value("OWNER"))
                .andExpect(jsonPath("$.members[1].userId").value(MEMBER))
                .andExpect(jsonPath("$.members[1].nickname").value("섬원"))
                .andExpect(jsonPath("$.members[1].role").value("MEMBER"))
                .andExpect(jsonPath("$.members[0].length()").value(3));
    }

    @Test
    @WithAuthUser(userId = ALONE)
    @DisplayName("멤버가 아닌 섬과 없는 섬은 같은 403 NOT_ISLAND_MEMBER")
    void islandDetailRequiresMember() throws Exception {
        mockMvc.perform(get("/api/islands/" + ownersIslandId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ISLAND_MEMBER"));
        mockMvc.perform(get("/api/islands/" + Long.MAX_VALUE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ISLAND_MEMBER"));
    }

    private void insertUser(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
    }

    private Long insertIsland(long ownerId, String name) {
        Long islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, ?, now(), now()) RETURNING id",
                Long.class,
                ownerId,
                name);
        insertMember(islandId, ownerId, "OWNER");
        return islandId;
    }

    private void insertMember(Long islandId, long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, now(), now())",
                islandId,
                userId,
                role);
    }
}
