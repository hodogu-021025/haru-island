package com.haruisland.island;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import com.haruisland.auth.UserSignedUpEvent;
import com.haruisland.common.error.BusinessException;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.island.service.IslandService;
import com.haruisland.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 가입 이벤트로 내 섬을 만드는지와 멤버 확인을 확인한다. 가입 API 대신 이벤트를 직접 발행한다 (specs/users.md).
 *
 * <p>테스트마다 트랜잭션을 열고 끝나면 롤백한다. 가입 서비스가 트랜잭션 안에서 이벤트를 발행하는 상황과 같다.
 */
@IntegrationTest
@Transactional
class IslandFacadeTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    IslandFacade islandFacade;

    @Autowired
    IslandService islandService;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("회원이 가입하면 '{닉네임}의 섬'이 생기고 가입한 사람이 섬장으로 들어간다")
    void createsMyIslandOnSignup() {
        long userId = insertUser();

        events.publishEvent(new UserSignedUpEvent(userId, "하루"));

        Map<String, Object> island =
                jdbcTemplate.queryForMap("SELECT id, name, theme_item_id FROM islands WHERE owner_id = ?", userId);
        assertThat(island).containsEntry("name", "하루의 섬").containsEntry("theme_item_id", null);
        assertThat(jdbcTemplate.queryForList(
                        "SELECT role FROM island_members WHERE island_id = ? AND user_id = ?",
                        String.class,
                        island.get("id"),
                        userId))
                .containsExactly("OWNER");
    }

    @Test
    @DisplayName("한 사람에게 내 섬을 두 번 만들 수 없다")
    void createMyIslandTwiceFails() {
        long userId = insertUser();
        islandService.createMyIsland(userId, "하루");

        assertThatThrownBy(() -> islandService.createMyIsland(userId, "하루"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_islands_owner_id");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("트랜잭션 밖에서 내 섬을 만들려고 하면 거부한다 (가입과 같은 트랜잭션이어야 함)")
    void createMyIslandRequiresTransaction() {
        Long userId = new TransactionTemplate(transactionManager).execute(status -> insertUser());
        try {
            assertThatThrownBy(() -> islandService.createMyIsland(userId, "하루"))
                    .isInstanceOf(IllegalTransactionStateException.class);
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT count(*) FROM islands WHERE owner_id = ?", Long.class, userId))
                    .isZero();
        } finally {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("탈퇴 정리를 트랜잭션 밖에서 부르면 거부한다 (탈퇴와 같은 트랜잭션이어야 함)")
    void deleteUserDataRequiresTransaction() {
        assertThatThrownBy(() -> islandFacade.deleteUserData(Long.MAX_VALUE))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    @DisplayName("DB가 없는 회원의 섬을 막는다")
    void rejectsIslandOfUnknownUser() {
        assertThatThrownBy(() -> islandService.createMyIsland(Long.MAX_VALUE, "하루"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_islands_owner_id");
    }

    // PostgreSQL은 트랜잭션 안에서 SQL 하나가 실패하면 이후 쿼리를 모두 거부하므로, 실패를 확인하는 검사는 테스트마다 하나씩 둔다.
    @Test
    @DisplayName("DB가 없는 회원의 소속을 막는다")
    void rejectsMembershipOfUnknownUser() {
        Long islandId = createIsland(insertUser());
        assertThatThrownBy(() -> insertMember(islandId, Long.MAX_VALUE, "MEMBER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_island_members_user_id");
    }

    @Test
    @DisplayName("섬장과 섬원은 멤버 확인을 통과한다")
    void requireMemberPasses() {
        long ownerId = insertUser();
        long memberId = insertUser();
        Long islandId = createIsland(ownerId);
        insertMember(islandId, memberId, "MEMBER");

        assertThatCode(() -> islandFacade.requireMember(islandId, ownerId)).doesNotThrowAnyException();
        assertThatCode(() -> islandFacade.requireMember(islandId, memberId)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("멤버가 아니거나 없는 섬이면 NOT_ISLAND_MEMBER로 거부한다")
    void requireMemberRejects() {
        long ownerId = insertUser();
        long strangerId = insertUser();
        Long islandId = createIsland(ownerId);
        Long strangersIslandId = createIsland(strangerId);

        assertThatThrownBy(() -> islandFacade.requireMember(islandId, strangerId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(IslandErrorCode.NOT_ISLAND_MEMBER);
        assertThatThrownBy(() -> islandFacade.requireMember(strangersIslandId, ownerId))
                .extracting("errorCode")
                .isEqualTo(IslandErrorCode.NOT_ISLAND_MEMBER);
        assertThatThrownBy(() -> islandFacade.requireMember(Long.MAX_VALUE, ownerId))
                .extracting("errorCode")
                .isEqualTo(IslandErrorCode.NOT_ISLAND_MEMBER);
        assertThatThrownBy(() -> islandFacade.requireMember(null, ownerId))
                .extracting("errorCode")
                .isEqualTo(IslandErrorCode.NOT_ISLAND_MEMBER);
    }

    @Test
    @DisplayName("멤버인지 예외 없이 true/false로 알려 준다 (섬장·섬원은 true, 남·없는 섬·null은 false)")
    void isMember() {
        long ownerId = insertUser();
        long memberId = insertUser();
        long strangerId = insertUser();
        Long islandId = createIsland(ownerId);
        Long strangersIslandId = createIsland(strangerId);
        insertMember(islandId, memberId, "MEMBER");

        assertThat(islandFacade.isMember(islandId, ownerId)).isTrue();
        assertThat(islandFacade.isMember(islandId, memberId)).isTrue();
        assertThat(islandFacade.isMember(islandId, strangerId)).isFalse();
        assertThat(islandFacade.isMember(strangersIslandId, ownerId)).isFalse();
        assertThat(islandFacade.isMember(Long.MAX_VALUE, ownerId)).isFalse();
        assertThat(islandFacade.isMember(null, ownerId)).isFalse();
        assertThat(islandFacade.isMember(islandId, null)).isFalse();
    }

    @Test
    @DisplayName("DB가 초대받은 섬을 한 사람당 1개까지만 허용한다")
    void oneInvitedIslandPerUser() {
        Long firstIslandId = createIsland(insertUser());
        Long secondIslandId = createIsland(insertUser());
        long memberId = insertUser();
        insertMember(firstIslandId, memberId, "MEMBER");

        assertThatThrownBy(() -> insertMember(secondIslandId, memberId, "MEMBER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_island_members_user_id_role");
    }

    @Test
    @DisplayName("DB가 같은 섬에 같은 사람이 두 번 들어가는 것을 막는다")
    void noDuplicateMembership() {
        long ownerId = insertUser();
        Long islandId = createIsland(ownerId);

        assertThatThrownBy(() -> insertMember(islandId, ownerId, "MEMBER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_island_members_island_id_user_id");
    }

    @Test
    @DisplayName("DB가 정해진 역할 말고는 저장하지 않는다")
    void roleCheck() {
        Long islandId = createIsland(insertUser());

        assertThatThrownBy(() -> insertMember(islandId, insertUser(), "ADMIN"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_island_members_role");
    }

    @Test
    @DisplayName("회원별 섬 수는 지금 속한 섬만 센다 (내 섬 포함, 나간 섬 제외)")
    void countIslandsOf() {
        long ownerId = insertUser();
        long memberId = insertUser();
        Long islandId = createIsland(ownerId);
        createIsland(memberId);

        assertThat(islandFacade.countIslandsOf(memberId)).isEqualTo(1);

        insertMember(islandId, memberId, "MEMBER");
        assertThat(islandFacade.countIslandsOf(memberId)).isEqualTo(2);
        assertThat(islandFacade.countIslandsOf(ownerId)).isEqualTo(1);

        jdbcTemplate.update("DELETE FROM island_members WHERE island_id = ? AND user_id = ?", islandId, memberId);
        assertThat(islandFacade.countIslandsOf(memberId)).isEqualTo(1);
        assertThat(islandFacade.countIslandsOf(Long.MAX_VALUE)).isZero();
    }

    @Test
    @DisplayName("전체 섬 수를 센다")
    void countIslands() {
        long before = islandFacade.countIslands();

        createIsland(insertUser());
        createIsland(insertUser());

        assertThat(islandFacade.countIslands()).isEqualTo(before + 2);
    }

    @Test
    @DisplayName("내 섬 요약은 섬 이름과 섬장을 뺀 섬원 수를 준다. 내 섬이 없으면 비어 있다")
    void findOwnedIsland() {
        long owner = insertUser();
        long member = insertUser();
        long noIsland = insertUser();
        Long islandId = createIsland(owner);

        assertThat(islandFacade.findOwnedIsland(owner)).contains(new OwnedIsland("하루의 섬", 0));

        insertMember(islandId, member, "MEMBER");

        assertThat(islandFacade.findOwnedIsland(owner)).contains(new OwnedIsland("하루의 섬", 1));
        // 섬원으로 들어가 있는 섬은 내 섬이 아니다.
        assertThat(islandFacade.findOwnedIsland(member)).isEmpty();
        assertThat(islandFacade.findOwnedIsland(noIsland)).isEmpty();
    }

    @Test
    @DisplayName("섬 이름을 여러 개 한 번에 읽고, 없는 섬은 빠진다")
    void islandNames() {
        Long first = islandService.createMyIsland(insertUser(), "노을");
        Long second = islandService.createMyIsland(insertUser(), "바다");

        assertThat(islandFacade.islandNames(List.of(first, second, Long.MAX_VALUE)))
                .containsOnly(entry(first, "노을의 섬"), entry(second, "바다의 섬"));
        assertThat(islandFacade.islandNames(List.of())).isEmpty();
    }

    private Long createIsland(long userId) {
        return islandService.createMyIsland(userId, "하루");
    }

    // 가입 API 대신 회원 행을 직접 넣는다. 제약이 가장 적은 "구글로만 가입한 회원" 모양 (이메일·비밀번호 없음).
    private long insertUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "섬" + NICKNAMES.incrementAndGet());
    }

    // 초대 수락은 2단계에서 만든다. 그 전까지는 DB 제약을 확인하려고 섬원 행을 직접 넣는다.
    private void insertMember(Long islandId, long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, now(), now())",
                islandId,
                userId,
                role);
    }
}
