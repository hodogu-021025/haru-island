package com.haruisland.island;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.common.error.BusinessException;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.support.IntegrationTest;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 테스트마다 트랜잭션을 열고 끝나면 롤백한다. 가입 서비스가 트랜잭션 안에서 부르는 상황과 같다. */
@IntegrationTest
@Transactional
class IslandFacadeTest {

    // users 테이블이 아직 없으므로 회원 번호는 겹치지 않는 아무 숫자를 쓴다.
    private static final AtomicLong USER_IDS = new AtomicLong(1_000_000);

    @Autowired
    IslandFacade islandFacade;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("내 섬을 만들면 '{닉네임}의 섬'이 생기고 만든 사람이 섬장으로 들어간다")
    void createMyIsland() {
        long userId = USER_IDS.incrementAndGet();

        Long islandId = islandFacade.createMyIsland(userId, "하루");

        Map<String, Object> island =
                jdbcTemplate.queryForMap("SELECT owner_id, name, theme_item_id FROM islands WHERE id = ?", islandId);
        assertThat(island)
                .containsEntry("owner_id", userId)
                .containsEntry("name", "하루의 섬")
                .containsEntry("theme_item_id", null);
        assertThat(jdbcTemplate.queryForList(
                        "SELECT role FROM island_members WHERE island_id = ? AND user_id = ?",
                        String.class,
                        islandId,
                        userId))
                .containsExactly("OWNER");
    }

    @Test
    @DisplayName("한 사람에게 내 섬을 두 번 만들 수 없다")
    void createMyIslandTwiceFails() {
        long userId = USER_IDS.incrementAndGet();
        islandFacade.createMyIsland(userId, "하루");

        assertThatThrownBy(() -> islandFacade.createMyIsland(userId, "하루"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("트랜잭션 밖에서 내 섬을 만들려고 하면 거부한다 (회원 생성과 같은 트랜잭션이어야 함)")
    void createMyIslandRequiresTransaction() {
        long userId = USER_IDS.incrementAndGet();

        assertThatThrownBy(() -> islandFacade.createMyIsland(userId, "하루"))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM islands WHERE owner_id = ?", Long.class, userId))
                .isZero();
    }

    @Test
    @DisplayName("섬장과 섬원은 멤버 확인을 통과한다")
    void requireMemberPasses() {
        long ownerId = USER_IDS.incrementAndGet();
        long memberId = USER_IDS.incrementAndGet();
        Long islandId = islandFacade.createMyIsland(ownerId, "하루");
        insertMember(islandId, memberId, "MEMBER");

        assertThatCode(() -> islandFacade.requireMember(islandId, ownerId)).doesNotThrowAnyException();
        assertThatCode(() -> islandFacade.requireMember(islandId, memberId)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("멤버가 아니거나 없는 섬이면 NOT_ISLAND_MEMBER로 거부한다")
    void requireMemberRejects() {
        long ownerId = USER_IDS.incrementAndGet();
        long strangerId = USER_IDS.incrementAndGet();
        Long islandId = islandFacade.createMyIsland(ownerId, "하루");
        Long strangersIslandId = islandFacade.createMyIsland(strangerId, "나그네");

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
    @DisplayName("DB가 초대받은 섬을 한 사람당 1개까지만 허용한다")
    void oneInvitedIslandPerUser() {
        Long firstIslandId = islandFacade.createMyIsland(USER_IDS.incrementAndGet(), "하나");
        Long secondIslandId = islandFacade.createMyIsland(USER_IDS.incrementAndGet(), "둘");
        long memberId = USER_IDS.incrementAndGet();
        insertMember(firstIslandId, memberId, "MEMBER");

        assertThatThrownBy(() -> insertMember(secondIslandId, memberId, "MEMBER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_island_members_user_id_role");
    }

    @Test
    @DisplayName("DB가 같은 섬에 같은 사람이 두 번 들어가는 것을 막는다")
    void noDuplicateMembership() {
        long ownerId = USER_IDS.incrementAndGet();
        Long islandId = islandFacade.createMyIsland(ownerId, "하루");

        assertThatThrownBy(() -> insertMember(islandId, ownerId, "MEMBER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_island_members_island_id_user_id");
    }

    @Test
    @DisplayName("DB가 정해진 역할 말고는 저장하지 않는다")
    void roleCheck() {
        Long islandId = islandFacade.createMyIsland(USER_IDS.incrementAndGet(), "하루");

        assertThatThrownBy(() -> insertMember(islandId, USER_IDS.incrementAndGet(), "ADMIN"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_island_members_role");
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
