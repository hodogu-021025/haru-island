package com.haruisland.island;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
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
 * 닉네임 초대 (specs/island.md "초대 흐름", "수락할 때 검사").
 *
 * <p>회원과 섬은 id를 정해서 SQL로 넣는다. 테스트마다 끝나면 되돌린다. 한 테스트 안에서 여러 사람으로 부르므로 요청마다 로그인한 사람을 정한다.
 */
@IntegrationTest
@Transactional
class IslandInviteApiTest {

    static final long OWNER = 8101;
    static final long ALONE = 8102;
    static final long OTHER_OWNER = 8103;
    static final long OTHER_MEMBER = 8104;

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
        // 초대 차단 표시도 Redis라 롤백되지 않는다. 섬 id가 테스트마다 새로 나와도 남은 표시가 섞이지 않게 지운다.
        var blockKeys = redisTemplate.keys("invite:block:*");
        if (!blockKeys.isEmpty()) redisTemplate.delete(blockKeys);
        clock.fixAt(Instant.parse("2026-12-07T03:00:00Z"));
        ownersIsland = insertUserWithIsland(OWNER, "섬장A");
        alonesIsland = insertUserWithIsland(ALONE, "혼자B");
        otherIsland = insertUserWithIsland(OTHER_OWNER, "다른섬장");
        insertUserWithIsland(OTHER_MEMBER, "다른섬원");
        insertMember(otherIsland, OTHER_MEMBER, "MEMBER");
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    // ---------------------------------------------------------------- 정상 흐름

    @Test
    @DisplayName("닉네임으로 초대하면 받는 사람의 목록에 보이고, 수락하면 섬원이 된다")
    void inviteAndAccept() throws Exception {
        long inviteId = inviteId(invite(OWNER, ownersIsland, "혼자b") // 대소문자 무시
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(ALONE))
                .andExpect(jsonPath("$.nickname").value("혼자B"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-14T03:00:00Z")));

        as(OWNER, get("/api/islands/" + ownersIsland + "/invites"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].inviteId").value(inviteId));
        as(ALONE, get("/api/invites"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].inviteId").value(inviteId))
                .andExpect(jsonPath("$.items[0].islandId").value(ownersIsland))
                .andExpect(jsonPath("$.items[0].islandName").value("섬장A의 섬"))
                .andExpect(jsonPath("$.items[0].inviterNickname").value("섬장A"))
                .andExpect(jsonPath("$.items[0].memberCount").value(1));

        as(ALONE, post("/api/invites/" + inviteId + "/accept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.islandId").value(ownersIsland))
                .andExpect(jsonPath("$.role").value("MEMBER"))
                .andExpect(jsonPath("$.theme").isEmpty());

        as(ALONE, get("/api/islands/me")).andExpect(jsonPath("$.items.length()").value(2));
        as(ALONE, get("/api/invites")).andExpect(jsonPath("$.items.length()").value(0));
        as(OWNER, get("/api/islands/" + ownersIsland + "/invites"))
                .andExpect(jsonPath("$.items.length()").value(0));
        assertThat(statusOf(inviteId)).isEqualTo("ACCEPTED");
    }

    @Test
    @DisplayName("같은 사람에게 다시 초대하면 기존 초대를 돌려주고, 만료됐으면 새로 만든다")
    void inviteAgain() throws Exception {
        long first = inviteId(invite(OWNER, ownersIsland, "혼자B"));
        long again = inviteId(invite(OWNER, ownersIsland, "혼자B").andExpect(status().isCreated()));
        assertThat(again).isEqualTo(first);

        clock.fixAt(Instant.parse("2026-12-15T03:00:00Z")); // 7일 지남
        long renewed = inviteId(invite(OWNER, ownersIsland, "혼자B").andExpect(status().isCreated()));

        assertThat(renewed).isNotEqualTo(first);
        assertThat(statusOf(first)).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("수락하면 내가 보낸 대기 중 초대는 모두 취소된다")
    void acceptCancelsMySentInvites() throws Exception {
        long mine = inviteId(invite(ALONE, alonesIsland, "섬장A"));
        long toMe = inviteId(invite(OWNER, ownersIsland, "혼자B"));

        as(ALONE, post("/api/invites/" + toMe + "/accept")).andExpect(status().isOk());

        assertThat(statusOf(mine)).isEqualTo("CANCELED");
        as(OWNER, get("/api/invites")).andExpect(jsonPath("$.items.length()").value(0));
    }

    // ---------------------------------------------------------------- 보내기 검사

    @Test
    @DisplayName("닉네임 초대는 새 초대만 1분에 10회까지 세고, 11번째는 429다. 다시 보내기와 404는 세지 않는다 (specs/rate-limit.md)")
    void inviteRateLimit() throws Exception {
        for (int i = 0; i < 10; i++) {
            insertUserWithIsland(8120 + i, "제한" + i);
            invite(OWNER, ownersIsland, "제한" + i).andExpect(status().isCreated());
        }

        invite(OWNER, ownersIsland, "제한0").andExpect(status().is2xxSuccessful());
        expectError(invite(OWNER, ownersIsland, "없는사람"), 404, "USER_NOT_FOUND");
        insertUserWithIsland(8130, "제한10");
        expectError(invite(OWNER, ownersIsland, "제한10"), 429, "TOO_MANY_REQUESTS");
        // 다른 사람의 횟수와는 따로 센다.
        invite(ALONE, alonesIsland, "제한10").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("섬장이 아니면 초대할 수 없다 (없는 섬도 같은 403)")
    void onlyOwnerInvites() throws Exception {
        expectError(invite(OTHER_MEMBER, otherIsland, "혼자B"), 403, "NOT_ISLAND_OWNER");
        expectError(invite(ALONE, ownersIsland, "혼자B"), 403, "NOT_ISLAND_OWNER");
        expectError(invite(OWNER, Long.MAX_VALUE, "혼자B"), 403, "NOT_ISLAND_OWNER");
    }

    @Test
    @DisplayName("없는 닉네임은 404, 나 자신과 초대를 받을 수 없는 사람은 409 INVITEE_UNAVAILABLE")
    void inviteeChecks() throws Exception {
        expectError(invite(OWNER, ownersIsland, "없는사람"), 404, "USER_NOT_FOUND");
        expectError(invite(OWNER, ownersIsland, "섬장A"), 409, "INVITEE_UNAVAILABLE");
        expectError(invite(OWNER, ownersIsland, "다른섬원"), 409, "INVITEE_UNAVAILABLE"); // 다른 섬 소속
        expectError(invite(OWNER, ownersIsland, "다른섬장"), 409, "INVITEE_UNAVAILABLE"); // 내 섬에 섬원이 있음
    }

    @Test
    @DisplayName("다른 섬에 속해 있으면 내 섬으로 초대를 보낼 수 없다")
    void memberOfOtherIslandCannotInvite() throws Exception {
        long othersOwnIsland =
                jdbcTemplate.queryForObject("SELECT id FROM islands WHERE owner_id = ?", Long.class, OTHER_MEMBER);

        expectError(invite(OTHER_MEMBER, othersOwnIsland, "혼자B"), 409, "INVITE_NOT_ALLOWED");
    }

    @Test
    @DisplayName("섬 인원이 6명이면 초대를 보낼 수 없다")
    void fullIslandCannotInvite() throws Exception {
        fillUp(ownersIsland, 5); // 섬장 포함 6명

        expectError(invite(OWNER, ownersIsland, "혼자B"), 409, "ISLAND_FULL");
    }

    // ---------------------------------------------------------------- 수락 검사

    @Test
    @DisplayName("보낸 뒤 섬이 가득 차면 수락할 수 없다")
    void fullIslandCannotAccept() throws Exception {
        long inviteId = inviteId(invite(OWNER, ownersIsland, "혼자B"));
        fillUp(ownersIsland, 5);

        expectError(as(ALONE, post("/api/invites/" + inviteId + "/accept")), 409, "ISLAND_FULL");
    }

    @Test
    @DisplayName("보낸 뒤 다른 섬에 들어갔으면 ISLAND_LIMIT_EXCEEDED, 내 섬에 섬원이 생겼으면 OWNER_HAS_MEMBERS")
    void inviteeStateChangedBeforeAccept() throws Exception {
        long inviteId = inviteId(invite(OWNER, ownersIsland, "혼자B"));

        insertUserWithIsland(8105, "새섬원");
        insertMember(alonesIsland, 8105, "MEMBER");
        expectError(as(ALONE, post("/api/invites/" + inviteId + "/accept")), 409, "OWNER_HAS_MEMBERS");

        jdbcTemplate.update("DELETE FROM island_members WHERE island_id = ? AND role = 'MEMBER'", alonesIsland);
        insertMember(otherIsland, ALONE, "MEMBER");
        expectError(as(ALONE, post("/api/invites/" + inviteId + "/accept")), 409, "ISLAND_LIMIT_EXCEEDED");
    }

    @Test
    @DisplayName("초대한 사람이 그 뒤 다른 섬에 들어갔으면 초대는 무효다")
    void inviterJoinedOtherIsland() throws Exception {
        long inviteId = inviteId(invite(OWNER, ownersIsland, "혼자B"));
        insertMember(otherIsland, OWNER, "MEMBER");

        expectError(as(ALONE, post("/api/invites/" + inviteId + "/accept")), 410, "INVITE_EXPIRED");
    }

    @Test
    @DisplayName("7일이 지난 초대는 목록에서 빠지고 수락·거절·취소할 수 없다 (410)")
    void expiredInvite() throws Exception {
        long inviteId = inviteId(invite(OWNER, ownersIsland, "혼자B"));
        clock.fixAt(Instant.parse("2026-12-15T03:00:00Z"));

        as(ALONE, get("/api/invites")).andExpect(jsonPath("$.items.length()").value(0));
        as(OWNER, get("/api/islands/" + ownersIsland + "/invites"))
                .andExpect(jsonPath("$.items.length()").value(0));
        expectError(as(ALONE, post("/api/invites/" + inviteId + "/accept")), 410, "INVITE_EXPIRED");
        // 대기 중으로 남아 있어도 만료됐으면 끝난 초대다. 거절·취소가 204로 상태를 바꾸지 않는다.
        expectError(as(ALONE, post("/api/invites/" + inviteId + "/decline")), 410, "INVITE_EXPIRED");
        expectError(as(OWNER, delete("/api/islands/" + ownersIsland + "/invites/" + inviteId)), 410, "INVITE_EXPIRED");
    }

    @Test
    @DisplayName("남의 초대는 수락·거절할 수 없다 (없는 초대와 같은 404)")
    void othersInvite() throws Exception {
        long inviteId = inviteId(invite(OWNER, ownersIsland, "혼자B"));

        expectError(as(OTHER_OWNER, post("/api/invites/" + inviteId + "/accept")), 404, "NOT_FOUND");
        expectError(as(OTHER_OWNER, post("/api/invites/" + inviteId + "/decline")), 404, "NOT_FOUND");
        expectError(as(ALONE, post("/api/invites/" + Long.MAX_VALUE + "/accept")), 404, "NOT_FOUND");
    }

    // ---------------------------------------------------------------- 취소·거절

    @Test
    @DisplayName("섬장이 취소한 초대는 수락할 수 없고, 다시 취소하면 410")
    void cancel() throws Exception {
        long inviteId = inviteId(invite(OWNER, ownersIsland, "혼자B"));

        expectError(
                as(ALONE, delete("/api/islands/" + ownersIsland + "/invites/" + inviteId)), 403, "NOT_ISLAND_OWNER");
        as(OWNER, delete("/api/islands/" + ownersIsland + "/invites/" + inviteId))
                .andExpect(status().isNoContent());

        expectError(as(ALONE, post("/api/invites/" + inviteId + "/accept")), 410, "INVITE_EXPIRED");
        expectError(as(OWNER, delete("/api/islands/" + ownersIsland + "/invites/" + inviteId)), 410, "INVITE_EXPIRED");
    }

    @Test
    @DisplayName("거절한 초대는 수락할 수 없다")
    void decline() throws Exception {
        long inviteId = inviteId(invite(OWNER, ownersIsland, "혼자B"));

        as(ALONE, post("/api/invites/" + inviteId + "/decline")).andExpect(status().isNoContent());

        assertThat(statusOf(inviteId)).isEqualTo("DECLINED");
        expectError(as(ALONE, post("/api/invites/" + inviteId + "/accept")), 410, "INVITE_EXPIRED");
    }

    @Test
    @DisplayName("차단하면 초대가 거절되고, 그 섬은 하루 동안 다시 초대할 수 없다 (차단을 알리지 않는 409). 다른 섬의 초대와 링크는 그대로다")
    void block() throws Exception {
        long inviteId = inviteId(invite(OWNER, ownersIsland, "혼자B"));

        as(ALONE, post("/api/invites/" + inviteId + "/block")).andExpect(status().isNoContent());

        assertThat(statusOf(inviteId)).isEqualTo("DECLINED");
        expectError(invite(OWNER, ownersIsland, "혼자B"), 409, "INVITEE_UNAVAILABLE");
        // 하루 뒤 저절로 풀린다 (Redis TTL이라 시계를 돌려 볼 수 없어 남은 시간으로 확인).
        assertThat(redisTemplate.getExpire("invite:block:" + ownersIsland + ":" + ALONE))
                .isBetween(23 * 3600L, 24 * 3600L);

        // 다른 섬장의 초대는 받는다.
        invite(OTHER_OWNER, otherIsland, "혼자B").andExpect(status().isCreated());
        // 링크는 받는 사람이 직접 여는 것이라 막지 않는다.
        String token = JsonPath.read(
                as(OWNER, post("/api/islands/" + ownersIsland + "/invite-link"))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.token");
        as(ALONE, post("/api/invite-links/" + token + "/accept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.islandId").value(ownersIsland));
    }

    @Test
    @DisplayName("차단도 거절과 같이 남의 초대는 404, 끝난 초대는 410이고, 그때는 차단하지 않는다")
    void blockChecks() throws Exception {
        long inviteId = inviteId(invite(OWNER, ownersIsland, "혼자B"));

        expectError(as(OTHER_OWNER, post("/api/invites/" + inviteId + "/block")), 404, "NOT_FOUND");
        assertThat(redisTemplate.hasKey("invite:block:" + ownersIsland + ":" + OTHER_OWNER))
                .isFalse();

        clock.fixAt(Instant.parse("2026-12-15T03:00:00Z"));
        expectError(as(ALONE, post("/api/invites/" + inviteId + "/block")), 410, "INVITE_EXPIRED");
        assertThat(redisTemplate.hasKey("invite:block:" + ownersIsland + ":" + ALONE))
                .isFalse();
    }

    @Test
    @DisplayName("닉네임이 비어 있으면 400")
    void blankNickname() throws Exception {
        expectError(invite(OWNER, ownersIsland, " "), 400, "INVALID_INPUT");
    }

    // ---------------------------------------------------------------- DB 제약
    // PostgreSQL은 트랜잭션 안에서 SQL 하나가 실패하면 이후 쿼리를 모두 거부하므로, 실패를 확인하는 검사는 테스트마다 하나씩 둔다.

    @Test
    @DisplayName("DB가 같은 섬에서 같은 사람에게 가는 대기 중 초대 두 개를 막는다")
    void rejectsTwoPendingInvitesToSamePerson() {
        insertPendingInvite(ownersIsland, OWNER, ALONE);

        assertThatThrownBy(() -> insertPendingInvite(ownersIsland, OWNER, ALONE))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_island_invites_island_id_invitee_id_pending");
    }

    @Test
    @DisplayName("대기 중이 아닌 초대는 같은 사람에게 여러 개 있어도 된다 (부분 unique)")
    void allowsFinishedInvitesToSamePerson() {
        long first = insertPendingInvite(ownersIsland, OWNER, ALONE);
        jdbcTemplate.update("UPDATE island_invites SET status = 'DECLINED' WHERE id = ?", first);

        insertPendingInvite(ownersIsland, OWNER, ALONE);

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM island_invites WHERE island_id = ? AND invitee_id = ?",
                        Long.class,
                        ownersIsland,
                        ALONE))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("DB가 나 자신에게 보내는 초대를 막는다")
    void rejectsSelfInvite() {
        assertThatThrownBy(() -> insertPendingInvite(ownersIsland, OWNER, OWNER))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_island_invites_not_self");
    }

    // ---------------------------------------------------------------- 도우미

    private ResultActions invite(long userId, long islandId, String nickname) throws Exception {
        return as(
                userId,
                post("/api/islands/" + islandId + "/invites")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\": \"" + nickname + "\"}"));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        var auth = UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority())));
        return mockMvc.perform(request.with(authentication(auth)));
    }

    private static long inviteId(ResultActions result) throws Exception {
        Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.inviteId");
        return id.longValue();
    }

    private static void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private String statusOf(long inviteId) {
        entityManager.flush(); // 테스트와 같은 트랜잭션이라 아직 반영 안 된 변경이 있을 수 있다
        return jdbcTemplate.queryForObject("SELECT status FROM island_invites WHERE id = ?", String.class, inviteId);
    }

    /** 섬에 섬원을 {@code count}명 더 넣는다. */
    private void fillUp(long islandId, int count) {
        for (int i = 0; i < count; i++) {
            long userId = 8110 + i;
            insertUserWithIsland(userId, "채움" + i);
            insertMember(islandId, userId, "MEMBER");
        }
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

    private long insertPendingInvite(long islandId, long inviterId, long inviteeId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO island_invites (island_id, inviter_id, invitee_id, status, expires_at, created_at, updated_at)"
                        + " VALUES (?, ?, ?, 'PENDING', now() + interval '7 days', now(), now()) RETURNING id",
                Long.class,
                islandId,
                inviterId,
                inviteeId);
    }
}
