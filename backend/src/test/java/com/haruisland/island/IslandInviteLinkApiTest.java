package com.haruisland.island;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.island.domain.InviteLinkToken;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * 초대 링크 (specs/island.md "초대 흐름", "초대 링크 주의점").
 *
 * <p>회원과 섬은 id를 정해서 SQL로 넣고 테스트마다 되돌린다. 호출 횟수 기록(Redis)은 되돌려지지 않으므로 요청마다 다른 IP를 쓴다.
 */
@IntegrationTest
@Transactional
class IslandInviteLinkApiTest {

    static final long OWNER = 8301;
    static final long ALONE = 8302;
    static final long ALONE2 = 8303;
    static final long OTHER_OWNER = 8304;
    static final long OTHER_MEMBER = 8305;
    static final long WITHDRAWN = 8309;

    static final AtomicInteger IP_SEQ = new AtomicInteger();

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    MutableClock clock;

    @Autowired
    EntityManager entityManager;

    Long ownersIsland;
    Long alonesIsland;
    Long otherIsland;

    @BeforeEach
    void setUp() {
        // 닉네임 초대 호출 제한(사용자당 1분 10회)은 Redis에 남아 롤백되지 않는다. 고정 id라 앞 테스트의 횟수가 쌓이지 않게 지운다.
        var rateKeys = redisTemplate.keys("rate:invite:*");
        if (!rateKeys.isEmpty()) redisTemplate.delete(rateKeys);
        clock.fixAt(Instant.parse("2026-12-07T03:00:00Z"));
        ownersIsland = insertUserWithIsland(OWNER, "링크섬장");
        alonesIsland = insertUserWithIsland(ALONE, "링크혼자");
        insertUserWithIsland(ALONE2, "링크혼자둘");
        otherIsland = insertUserWithIsland(OTHER_OWNER, "링크다른섬장");
        insertUserWithIsland(OTHER_MEMBER, "링크다른섬원");
        insertMember(otherIsland, OTHER_MEMBER, "MEMBER");
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    // ---------------------------------------------------------------- 정상 흐름

    @Test
    @DisplayName("링크를 만들면 토큰은 응답에만 있고, 링크 정보를 보고 여러 사람이 수락할 수 있다")
    void createAndAccept() throws Exception {
        String token = token(as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.expiresAt").value("2026-12-14T03:00:00Z")));

        assertThat(token).matches("[A-Za-z0-9_-]{43}");
        String stored = jdbcTemplate.queryForObject(
                "SELECT token_hash FROM island_invite_links WHERE island_id = ?", String.class, ownersIsland);
        assertThat(stored).isNotEqualTo(token).isEqualTo(InviteLinkToken.hashOf(token));

        as(OWNER, get("/api/islands/" + ownersIsland + "/invites"))
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.inviteLink.expiresAt").value("2026-12-14T03:00:00Z"))
                .andExpect(jsonPath("$.inviteLink.token").doesNotExist());
        as(ALONE, get("/api/invite-links/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.islandId").value(ownersIsland))
                .andExpect(jsonPath("$.islandName").value("링크섬장의 섬"))
                .andExpect(jsonPath("$.ownerNickname").value("링크섬장"))
                .andExpect(jsonPath("$.memberCount").value(1));

        as(ALONE, post("/api/invite-links/" + token + "/accept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.islandId").value(ownersIsland))
                .andExpect(jsonPath("$.role").value("MEMBER"));
        as(ALONE2, post("/api/invite-links/" + token + "/accept")).andExpect(status().isOk());

        as(ALONE2, get("/api/invite-links/" + token))
                .andExpect(jsonPath("$.memberCount").value(3));
    }

    @Test
    @DisplayName("새로 만들면 이전 링크는 바로 무효가 된다")
    void recreateRevokesPrevious() throws Exception {
        String first = token(as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link")));
        String second = token(as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link")));

        expectError(as(ALONE, get("/api/invite-links/" + first)), 410, "INVITE_EXPIRED");
        expectError(as(ALONE, post("/api/invite-links/" + first + "/accept")), 410, "INVITE_EXPIRED");
        as(ALONE, get("/api/invite-links/" + second)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("폐기한 링크는 볼 수도 수락할 수도 없고, 다시 폐기해도 204")
    void revoke() throws Exception {
        String token = token(as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link")));

        as(OWNER, delete("/api/islands/" + ownersIsland + "/invite-link")).andExpect(status().isNoContent());
        as(OWNER, delete("/api/islands/" + ownersIsland + "/invite-link")).andExpect(status().isNoContent());

        expectError(as(ALONE, get("/api/invite-links/" + token)), 410, "INVITE_EXPIRED");
        expectError(as(ALONE, post("/api/invite-links/" + token + "/accept")), 410, "INVITE_EXPIRED");
        as(OWNER, get("/api/islands/" + ownersIsland + "/invites"))
                .andExpect(jsonPath("$.inviteLink").value(nullValue()));
    }

    @Test
    @DisplayName("7일이 지난 링크는 볼 수도 수락할 수도 없다")
    void expired() throws Exception {
        String token = token(as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link")));
        clock.fixAt(Instant.parse("2026-12-15T03:00:00Z"));

        expectError(as(ALONE, get("/api/invite-links/" + token)), 410, "INVITE_EXPIRED");
        expectError(as(ALONE, post("/api/invite-links/" + token + "/accept")), 410, "INVITE_EXPIRED");
        as(OWNER, get("/api/islands/" + ownersIsland + "/invites"))
                .andExpect(jsonPath("$.inviteLink").value(nullValue()));
    }

    @Test
    @DisplayName("없는 토큰과 너무 긴 토큰은 410")
    void unknownToken() throws Exception {
        expectError(
                as(ALONE, get("/api/invite-links/" + InviteLinkToken.generate().value())), 410, "INVITE_EXPIRED");
        expectError(as(ALONE, get("/api/invite-links/" + "a".repeat(65))), 410, "INVITE_EXPIRED");
        expectError(
                as(ALONE, post("/api/invite-links/" + InviteLinkToken.generate().value() + "/accept")),
                410,
                "INVITE_EXPIRED");
    }

    // ---------------------------------------------------------------- 만들기 검사

    @Test
    @DisplayName("섬장만 링크를 만들고 폐기할 수 있다")
    void onlyOwner() throws Exception {
        expectError(as(ALONE, post("/api/islands/" + ownersIsland + "/invite-link")), 403, "NOT_ISLAND_OWNER");
        expectError(as(ALONE, delete("/api/islands/" + ownersIsland + "/invite-link")), 403, "NOT_ISLAND_OWNER");
        expectError(as(OTHER_MEMBER, post("/api/islands/" + otherIsland + "/invite-link")), 403, "NOT_ISLAND_OWNER");
    }

    @Test
    @DisplayName("다른 섬에 속해 있으면 내 섬의 링크를 만들 수 없다")
    void memberOfOtherIslandCannotCreate() throws Exception {
        long ownIsland =
                jdbcTemplate.queryForObject("SELECT id FROM islands WHERE owner_id = ?", Long.class, OTHER_MEMBER);

        expectError(as(OTHER_MEMBER, post("/api/islands/" + ownIsland + "/invite-link")), 409, "INVITE_NOT_ALLOWED");
    }

    // ---------------------------------------------------------------- 수락 검사

    @Test
    @DisplayName("섬장이나 이미 들어온 섬원이 링크를 열어 수락하면 409 INVITEE_UNAVAILABLE, 문구는 \"이미 이 섬의 멤버입니다\"")
    void alreadyInIsland() throws Exception {
        String token = token(as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link")));
        as(ALONE, post("/api/invite-links/" + token + "/accept")).andExpect(status().isOk());

        expectError(as(OWNER, post("/api/invite-links/" + token + "/accept")), 409, "INVITEE_UNAVAILABLE");
        expectError(as(ALONE, post("/api/invite-links/" + token + "/accept")), 409, "INVITEE_UNAVAILABLE")
                .andExpect(jsonPath("$.message").value("이미 이 섬의 멤버입니다"));
    }

    @Test
    @DisplayName("다른 섬 소속이면 ISLAND_LIMIT_EXCEEDED, 내 섬에 섬원이 있으면 OWNER_HAS_MEMBERS, 가득 차면 ISLAND_FULL")
    void acceptChecks() throws Exception {
        String token = token(as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link")));

        expectError(as(OTHER_MEMBER, post("/api/invite-links/" + token + "/accept")), 409, "ISLAND_LIMIT_EXCEEDED");
        expectError(as(OTHER_OWNER, post("/api/invite-links/" + token + "/accept")), 409, "OWNER_HAS_MEMBERS");

        for (int i = 0; i < 5; i++) {
            long userId = 8310 + i;
            insertUserWithIsland(userId, "링크채움" + i);
            insertMember(ownersIsland, userId, "MEMBER");
        }
        expectError(as(ALONE, post("/api/invite-links/" + token + "/accept")), 409, "ISLAND_FULL");
    }

    @Test
    @DisplayName("탈퇴한 회원은 링크를 수락할 수 없다 (탈퇴와 겹친 수락, #173)")
    void withdrawnUserCannotAccept() throws Exception {
        String token = token(as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link")));
        // 수락 요청이 필터를 지난 뒤 탈퇴가 커밋된 상태: 회원 행은 익명화되고 내 섬은 지워져 있다.
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at, withdrawn_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, NULL, 'USER', 'WITHDRAWN', now(), now(), now())",
                WITHDRAWN);

        expectError(as(WITHDRAWN, post("/api/invite-links/" + token + "/accept")), 401, "ACCESS_TOKEN_INVALID");

        Integer joined = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM island_members WHERE user_id = ?", Integer.class, WITHDRAWN);
        assertThat(joined).isZero();
    }

    @Test
    @DisplayName("링크를 만든 섬장이 다른 섬에 들어갔으면 링크는 무효다")
    void creatorJoinedOtherIsland() throws Exception {
        String token = token(as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link")));
        insertMember(otherIsland, OWNER, "MEMBER");

        expectError(as(ALONE, post("/api/invite-links/" + token + "/accept")), 410, "INVITE_EXPIRED");
    }

    @Test
    @DisplayName("다른 섬에 들어가면 내가 보낸 초대와 내 섬의 링크가 모두 무효가 된다")
    void joiningRevokesMyLinkAndInvites() throws Exception {
        String myLink = token(as(ALONE, post("/api/islands/" + alonesIsland + "/invite-link")));
        long mySentInvite = inviteId(as(
                ALONE,
                post("/api/islands/" + alonesIsland + "/invites")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\": \"링크혼자둘\"}")));
        String ownersLink = token(as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link")));

        as(ALONE, post("/api/invite-links/" + ownersLink + "/accept")).andExpect(status().isOk());

        expectError(as(ALONE2, get("/api/invite-links/" + myLink)), 410, "INVITE_EXPIRED");
        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT status FROM island_invites WHERE id = ?", String.class, mySentInvite))
                .isEqualTo("CANCELED");
    }

    @Test
    @DisplayName("닉네임 초대를 수락해도 내 섬의 링크가 무효가 된다")
    void nicknameAcceptRevokesMyLink() throws Exception {
        String myLink = token(as(ALONE, post("/api/islands/" + alonesIsland + "/invite-link")));
        long inviteId = inviteId(as(
                OWNER,
                post("/api/islands/" + ownersIsland + "/invites")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\": \"링크혼자\"}")));

        as(ALONE, post("/api/invites/" + inviteId + "/accept")).andExpect(status().isOk());

        expectError(as(ALONE2, get("/api/invite-links/" + myLink)), 410, "INVITE_EXPIRED");
    }

    // ---------------------------------------------------------------- 보안

    @Test
    @DisplayName("링크 정보는 한 IP에서 1분에 20번까지 볼 수 있다. 없는 토큰도 센다")
    void limitsInfoPerIp() throws Exception {
        String ip = nextIp();
        String unknown = InviteLinkToken.generate().value();
        for (int i = 0; i < 20; i++) {
            as(ALONE, get("/api/invite-links/" + unknown), ip).andExpect(status().isGone());
        }

        expectError(as(ALONE, get("/api/invite-links/" + unknown), ip), 429, "TOO_MANY_REQUESTS");
        as(ALONE, get("/api/invite-links/" + unknown)).andExpect(status().isGone()); // 다른 IP는 막히지 않는다
    }

    @Test
    @DisplayName("로그인하지 않으면 링크 정보를 볼 수 없다")
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/invite-links/" + InviteLinkToken.generate().value()))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- DB 제약
    // PostgreSQL은 트랜잭션 안에서 SQL 하나가 실패하면 이후 쿼리를 모두 거부하므로, 실패를 확인하는 검사는 테스트마다 하나씩 둔다.

    @Test
    @DisplayName("DB가 한 섬에 폐기되지 않은 링크 두 개를 막는다")
    void rejectsTwoActiveLinks() {
        insertLink(ownersIsland, "a".repeat(64), false);

        assertThatThrownBy(() -> insertLink(ownersIsland, "b".repeat(64), false))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_island_invite_links_island_id_active");
    }

    @Test
    @DisplayName("폐기된 링크는 여러 개 있어도 된다 (부분 unique)")
    void allowsManyRevokedLinks() {
        insertLink(ownersIsland, "a".repeat(64), true);
        insertLink(ownersIsland, "b".repeat(64), true);
        insertLink(ownersIsland, "c".repeat(64), false);

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM island_invite_links WHERE island_id = ?", Long.class, ownersIsland))
                .isEqualTo(3);
    }

    @Test
    @DisplayName("DB가 같은 토큰 해시를 막는다")
    void rejectsDuplicateTokenHash() {
        insertLink(ownersIsland, "a".repeat(64), true);

        assertThatThrownBy(() -> insertLink(ownersIsland, "a".repeat(64), false))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_island_invite_links_token_hash");
    }

    private void insertLink(long islandId, String tokenHash, boolean revoked) {
        jdbcTemplate.update(
                "INSERT INTO island_invite_links (island_id, creator_id, token_hash, expires_at, revoked, created_at,"
                        + " updated_at) VALUES (?, ?, ?, now() + interval '7 days', ?, now(), now())",
                islandId,
                OWNER,
                tokenHash,
                revoked);
    }

    // ---------------------------------------------------------------- 도우미

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return as(userId, request, nextIp());
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String ip) throws Exception {
        var auth = UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority())));
        return mockMvc.perform(request.with(authentication(auth)).with(r -> {
            r.setRemoteAddr(ip);
            return r;
        }));
    }

    private static String nextIp() {
        int n = IP_SEQ.incrementAndGet();
        return "10.98." + (n / 250) + "." + (n % 250 + 1);
    }

    private static String token(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.token");
    }

    private static long inviteId(ResultActions result) throws Exception {
        Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.inviteId");
        return id.longValue();
    }

    private static ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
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
