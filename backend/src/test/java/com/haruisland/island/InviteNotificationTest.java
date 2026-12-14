package com.haruisland.island;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.haruisland.island.service.IslandInviteService;
import com.haruisland.support.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 초대 알림은 커밋된 뒤에만 보낸다 (specs/island.md "초대 알림").
 *
 * <p>커밋을 확인해야 하므로 이 테스트는 트랜잭션으로 감싸지 않는다. 넣은 행은 끝날 때 지운다.
 */
@IntegrationTest
class InviteNotificationTest {

    static final long OWNER = 8201;
    static final long INVITEE = 8202;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    IslandInviteService inviteService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @MockitoSpyBean
    SimpMessagingTemplate messagingTemplate;

    Long islandId;

    @BeforeEach
    void setUp() {
        // 닉네임 초대 호출 제한(사용자당 1분 10회)은 Redis에 남아 롤백되지 않는다. 고정 id라 앞 테스트의 횟수가 쌓이지 않게 지운다.
        var rateKeys = redisTemplate.keys("rate:invite:*");
        if (!rateKeys.isEmpty()) redisTemplate.delete(rateKeys);
        islandId = insertUserWithIsland(OWNER, "알림섬장");
        insertUserWithIsland(INVITEE, "알림받는이");
    }

    @AfterEach
    void cleanUp() {
        // 섬을 지우면 섬원·초대도 함께 지워진다 (ON DELETE CASCADE).
        jdbcTemplate.update("DELETE FROM island_invites WHERE inviter_id IN (?, ?)", OWNER, INVITEE);
        jdbcTemplate.update("DELETE FROM island_members WHERE user_id IN (?, ?)", OWNER, INVITEE);
        jdbcTemplate.update("DELETE FROM islands WHERE owner_id IN (?, ?)", OWNER, INVITEE);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?)", OWNER, INVITEE);
    }

    @Test
    @DisplayName("초대가 커밋되면 받는 사람에게 알림을 보낸다")
    void notifiesAfterCommit() {
        inviteService.invite(islandId, OWNER, "알림받는이");

        verify(messagingTemplate)
                .convertAndSendToUser(eq(String.valueOf(INVITEE)), eq("/queue/notifications"), any(Object.class));
    }

    @Test
    @DisplayName("초대가 되돌려지면 알림을 보내지 않는다")
    void noNotificationOnRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            inviteService.invite(islandId, OWNER, "알림받는이");
            status.setRollbackOnly();
        });

        verify(messagingTemplate, never())
                .convertAndSendToUser(any(String.class), any(String.class), any(Object.class));
    }

    private Long insertUserWithIsland(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
        Long created = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, ?, now(), now()) RETURNING id",
                Long.class,
                id,
                nickname + "의 섬");
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at)"
                        + " VALUES (?, ?, 'OWNER', now(), now())",
                created,
                id);
        return created;
    }
}
