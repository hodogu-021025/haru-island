package com.haruisland.island;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.island.IslandMemberRemovedEvent.Reason;
import com.haruisland.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴할 때 섬 데이터 정리 ({@link IslandFacade#deleteUserData}, specs/island.md "탈퇴하면").
 *
 * <p>탈퇴 트랜잭션 대신 테스트 트랜잭션 안에서 부르고, 끝나면 되돌린다.
 */
@IntegrationTest
@Transactional
@RecordApplicationEvents
class IslandWithdrawalTest {

    static final long OWNER = 8501;
    static final long MEMBER = 8502;
    static final long MEMBER2 = 8503;
    static final long OTHER_OWNER = 8504;

    @Autowired
    IslandFacade islandFacade;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ApplicationEvents events;

    long ownersIsland;
    long membersIsland;
    long otherIsland;

    @BeforeEach
    void setUp() {
        ownersIsland = insertUserWithIsland(OWNER, "탈퇴섬장");
        membersIsland = insertUserWithIsland(MEMBER, "탈퇴섬원");
        insertUserWithIsland(MEMBER2, "탈퇴섬원둘");
        otherIsland = insertUserWithIsland(OTHER_OWNER, "탈퇴다른섬장");
        insertMember(ownersIsland, MEMBER, "MEMBER");
        insertMember(ownersIsland, MEMBER2, "MEMBER");
    }

    @Test
    @DisplayName("섬장이 탈퇴하면 내 섬과 소속·초대가 지워지고, 섬원마다 ISLAND_DELETED 이벤트가 나간다")
    void ownerWithdraws() {
        insertInvite(ownersIsland, OWNER, OTHER_OWNER);

        islandFacade.deleteUserData(OWNER);

        assertThat(count("SELECT count(*) FROM islands WHERE id = ?", ownersIsland))
                .isZero();
        assertThat(count("SELECT count(*) FROM island_members WHERE island_id = ?", ownersIsland))
                .isZero();
        assertThat(count("SELECT count(*) FROM island_invites WHERE island_id = ?", ownersIsland))
                .isZero();
        assertThat(events.stream(IslandMemberRemovedEvent.class))
                .containsExactlyInAnyOrder(
                        new IslandMemberRemovedEvent(ownersIsland, MEMBER, Reason.ISLAND_DELETED),
                        new IslandMemberRemovedEvent(ownersIsland, MEMBER2, Reason.ISLAND_DELETED));
        // 섬원은 자기 섬만 남는다 ("혼자" 상태)
        assertThat(islandFacade.countIslandsOf(MEMBER)).isEqualTo(1);
        assertThat(islandFacade.countIslandsOf(MEMBER2)).isEqualTo(1);
    }

    @Test
    @DisplayName("섬원이 탈퇴하면 그 섬에서 나가고 내 섬도 지워지며, 받은 대기 중 초대는 취소된다")
    void memberWithdraws() {
        long received = insertInvite(otherIsland, OTHER_OWNER, MEMBER);

        islandFacade.deleteUserData(MEMBER);

        assertThat(count("SELECT count(*) FROM island_members WHERE user_id = ?", MEMBER))
                .isZero();
        assertThat(count("SELECT count(*) FROM islands WHERE id = ?", membersIsland))
                .isZero();
        assertThat(islandFacade.memberIds(ownersIsland)).containsExactlyInAnyOrder(OWNER, MEMBER2);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT status FROM island_invites WHERE id = ?", String.class, received))
                .isEqualTo("CANCELED");
        assertThat(events.stream(IslandMemberRemovedEvent.class))
                .containsExactly(new IslandMemberRemovedEvent(ownersIsland, MEMBER, Reason.LEFT));
    }

    @Test
    @DisplayName("여러 번 불러도 된다")
    void idempotent() {
        islandFacade.deleteUserData(OWNER);
        islandFacade.deleteUserData(OWNER);

        assertThat(islandFacade.countIslandsOf(OWNER)).isZero();
    }

    private long count(String sql, long id) {
        return jdbcTemplate.queryForObject(sql, Long.class, id);
    }

    private long insertInvite(long islandId, long inviterId, long inviteeId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO island_invites (island_id, inviter_id, invitee_id, status, expires_at, created_at, updated_at)"
                        + " VALUES (?, ?, ?, 'PENDING', now() + interval '7 days', now(), now()) RETURNING id",
                Long.class,
                islandId,
                inviterId,
                inviteeId);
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
