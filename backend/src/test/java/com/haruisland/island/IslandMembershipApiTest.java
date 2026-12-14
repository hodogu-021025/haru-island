package com.haruisland.island;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.island.IslandMemberRemovedEvent.Reason;
import com.haruisland.support.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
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
 * 섬 나가기 · 내보내기 (specs/island.md "나가기 · 내보내기").
 *
 * <p>회원과 섬은 id를 정해서 SQL로 넣고 테스트마다 되돌린다. WebSocket 종료는 실시간 기능이 커밋 뒤에 하므로, 여기서는 이벤트가 발행됐는지만
 * 본다.
 */
@IntegrationTest
@Transactional
@RecordApplicationEvents
class IslandMembershipApiTest {

    static final long OWNER = 8401;
    static final long MEMBER = 8402;
    static final long MEMBER2 = 8403;
    static final long OUTSIDER = 8404;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ApplicationEvents events;

    Long ownersIsland;
    Long outsidersIsland;

    @BeforeEach
    void setUp() {
        // 닉네임 초대 호출 제한(사용자당 1분 10회)은 Redis에 남아 롤백되지 않는다. 고정 id라 앞 테스트의 횟수가 쌓이지 않게 지운다.
        var rateKeys = redisTemplate.keys("rate:invite:*");
        if (!rateKeys.isEmpty()) redisTemplate.delete(rateKeys);
        ownersIsland = insertUserWithIsland(OWNER, "나가기섬장");
        insertUserWithIsland(MEMBER, "나가기섬원");
        insertUserWithIsland(MEMBER2, "나가기섬원둘");
        outsidersIsland = insertUserWithIsland(OUTSIDER, "나가기바깥");
        insertMember(ownersIsland, MEMBER, "MEMBER");
        insertMember(ownersIsland, MEMBER2, "MEMBER");
    }

    // ---------------------------------------------------------------- 나가기

    @Test
    @DisplayName("섬원이 나가면 소속이 없어지고 이벤트가 발행된다. 다시 초대받을 수 있다")
    void leave() throws Exception {
        as(MEMBER, delete("/api/islands/" + ownersIsland + "/members/me")).andExpect(status().isNoContent());

        as(MEMBER, get("/api/islands/me"))
                .andExpect(jsonPath("$.items.length()").value(1));
        as(OWNER, get("/api/islands/" + ownersIsland))
                .andExpect(jsonPath("$.members.length()").value(2));
        assertThat(events.stream(IslandMemberRemovedEvent.class))
                .containsExactly(new IslandMemberRemovedEvent(ownersIsland, MEMBER, Reason.LEFT));

        as(
                        OWNER,
                        post("/api/islands/" + ownersIsland + "/invites")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"nickname\": \"나가기섬원\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("섬장은 내 섬에서 나갈 수 없다")
    void ownerCannotLeave() throws Exception {
        expectError(as(OWNER, delete("/api/islands/" + ownersIsland + "/members/me")), 409, "OWNER_CANNOT_LEAVE");
        assertThat(events.stream(IslandMemberRemovedEvent.class)).isEmpty();
    }

    @Test
    @DisplayName("멤버가 아닌 섬과 없는 섬에서는 나갈 수 없다 (같은 403)")
    void leaveRequiresMember() throws Exception {
        expectError(as(OUTSIDER, delete("/api/islands/" + ownersIsland + "/members/me")), 403, "NOT_ISLAND_MEMBER");
        expectError(as(OUTSIDER, delete("/api/islands/" + Long.MAX_VALUE + "/members/me")), 403, "NOT_ISLAND_MEMBER");
    }

    @Test
    @DisplayName("마지막 섬원이 나가면 섬장은 다시 다른 섬의 초대를 받을 수 있다")
    void lastMemberLeaves() throws Exception {
        as(MEMBER, delete("/api/islands/" + ownersIsland + "/members/me")).andExpect(status().isNoContent());
        as(MEMBER2, delete("/api/islands/" + ownersIsland + "/members/me")).andExpect(status().isNoContent());

        as(
                        OUTSIDER,
                        post("/api/islands/" + outsidersIsland + "/invites")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"nickname\": \"나가기섬장\"}"))
                .andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- 내보내기

    @Test
    @DisplayName("섬장이 섬원을 내보내면 소속이 없어지고 이벤트가 발행된다")
    void kick() throws Exception {
        as(OWNER, delete("/api/islands/" + ownersIsland + "/members/" + MEMBER)).andExpect(status().isNoContent());

        as(MEMBER, get("/api/islands/me"))
                .andExpect(jsonPath("$.items.length()").value(1));
        expectError(as(MEMBER, get("/api/islands/" + ownersIsland)), 403, "NOT_ISLAND_MEMBER");
        assertThat(events.stream(IslandMemberRemovedEvent.class))
                .containsExactly(new IslandMemberRemovedEvent(ownersIsland, MEMBER, Reason.KICKED));
    }

    @Test
    @DisplayName("섬장이 아니면 내보낼 수 없다 (없는 섬도 같은 403)")
    void kickRequiresOwner() throws Exception {
        expectError(
                as(MEMBER, delete("/api/islands/" + ownersIsland + "/members/" + MEMBER2)), 403, "NOT_ISLAND_OWNER");
        expectError(
                as(OWNER, delete("/api/islands/" + Long.MAX_VALUE + "/members/" + MEMBER)), 403, "NOT_ISLAND_OWNER");
    }

    @Test
    @DisplayName("이 섬의 섬원이 아닌 사람과 나 자신은 404")
    void kickTargetMustBeMember() throws Exception {
        expectError(as(OWNER, delete("/api/islands/" + ownersIsland + "/members/" + OUTSIDER)), 404, "NOT_FOUND");
        expectError(as(OWNER, delete("/api/islands/" + ownersIsland + "/members/" + OWNER)), 404, "NOT_FOUND");
        expectError(as(OWNER, delete("/api/islands/" + ownersIsland + "/members/" + Long.MAX_VALUE)), 404, "NOT_FOUND");
        assertThat(events.stream(IslandMemberRemovedEvent.class)).isEmpty();
    }

    @Test
    @DisplayName("이미 나간 섬원을 다시 내보내면 404")
    void kickAfterLeave() throws Exception {
        as(MEMBER, delete("/api/islands/" + ownersIsland + "/members/me")).andExpect(status().isNoContent());

        expectError(as(OWNER, delete("/api/islands/" + ownersIsland + "/members/" + MEMBER)), 404, "NOT_FOUND");
    }

    // ---------------------------------------------------------------- 도우미

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        var auth = UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority())));
        return mockMvc.perform(request.with(authentication(auth)));
    }

    private static void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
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
