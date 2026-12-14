package com.haruisland.island;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.common.error.BusinessException;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.island.service.IslandInviteService;
import com.haruisland.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 여러 사람이 같은 섬 초대를 동시에 수락할 때 (specs/island.md "동시에 수락하면"). 섬 행 잠금 덕분에 6명을 넘지 않는지 실제로 커밋하며 확인한다.
 *
 * <p>트랜잭션으로 감싸지 않아서 요청마다 따로 커밋하고, {@code FOR UPDATE} 잠금이 실제로 기다린다. 넣은 데이터는 끝날 때 직접 지운다.
 */
@IntegrationTest
class IslandInviteConcurrencyTest {

    // 테스트끼리 회원 번호가 겹치지 않게 클래스마다 다른 번호대를 쓴다 (CONVENTIONS.md "백엔드 테스트").
    static final long OWNER = 8901;
    static final long[] MEMBERS = {8902, 8903, 8904, 8905};
    static final long[] JOINERS = {8906, 8907};

    @Autowired
    IslandInviteService inviteService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    long islandId;
    final List<Long> inviteIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        insertUser(OWNER);
        islandId = insertIsland(OWNER);
        insertMember(islandId, OWNER, "OWNER");
        for (long member : MEMBERS) {
            insertUser(member);
            insertMember(islandId, member, "MEMBER");
        }
        // 수락하는 두 사람은 혼자인 내 섬이 있고, 둘 다 같은 섬의 초대를 받아 두었다.
        for (long joiner : JOINERS) {
            insertUser(joiner);
            insertMember(insertIsland(joiner), joiner, "OWNER");
            inviteIds.add(jdbcTemplate.queryForObject(
                    "INSERT INTO island_invites (island_id, inviter_id, invitee_id, status, expires_at, created_at,"
                            + " updated_at) VALUES (?, ?, ?, 'PENDING', now() + interval '7 days', now(), now())"
                            + " RETURNING id",
                    Long.class,
                    islandId,
                    OWNER,
                    joiner));
        }
    }

    @AfterEach
    void cleanUp() {
        List<Long> users = new ArrayList<>(List.of(OWNER));
        for (long id : MEMBERS) users.add(id);
        for (long id : JOINERS) users.add(id);
        String in = String.join(",", users.stream().map(String::valueOf).toList());
        jdbcTemplate.update(
                "DELETE FROM island_invites WHERE inviter_id IN (" + in + ") OR invitee_id IN (" + in + ")");
        jdbcTemplate.update("DELETE FROM island_members WHERE user_id IN (" + in + ")");
        jdbcTemplate.update("DELETE FROM islands WHERE owner_id IN (" + in + ")");
        jdbcTemplate.update("DELETE FROM users WHERE id IN (" + in + ")");
    }

    @Test
    @DisplayName("5명인 섬에 두 사람이 동시에 수락하면 한 명만 들어가고, 다른 한 명은 ISLAND_FULL")
    void concurrentAcceptsAtLimit() throws Exception {
        List<String> outcomes = runAtOnce(2, i -> accept(inviteIds.get(i), JOINERS[i]));

        assertThat(outcomes).containsExactlyInAnyOrder("OK", IslandErrorCode.ISLAND_FULL.code());
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM island_members WHERE island_id = ?", Integer.class, islandId))
                .isEqualTo(6);
    }

    private String accept(long inviteId, long userId) {
        try {
            inviteService.accept(inviteId, userId);
            return "OK";
        } catch (BusinessException e) {
            return e.getErrorCode().code();
        }
    }

    /** 작업들을 동시에 시작하고 결과를 순서대로 모은다. */
    private List<String> runAtOnce(int count, Task task) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(count);
        try {
            CountDownLatch ready = new CountDownLatch(count);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                Callable<String> call = () -> {
                    ready.countDown();
                    start.await();
                    return task.run(index);
                };
                futures.add(executor.submit(call));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> future : futures) {
                outcomes.add(future.get(20, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            executor.shutdownNow();
        }
    }

    @FunctionalInterface
    private interface Task {
        String run(int index);
    }

    private void insertUser(long id) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                "동시초대" + id);
    }

    private long insertIsland(long ownerId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, ?, now(), now()) RETURNING id",
                Long.class,
                ownerId,
                "동시초대" + ownerId + "의 섬");
    }

    private void insertMember(long islandId, long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, now(), now())",
                islandId,
                userId,
                role);
    }
}
