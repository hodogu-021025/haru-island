package com.haruisland.record;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.auth.domain.User;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 탈퇴 때 하루 기록을 지우는 입구를 확인한다. 테스트마다 트랜잭션을 열고 끝나면 롤백한다 (탈퇴 서비스가 트랜잭션 안에서 부르는 상황). */
@IntegrationTest
@Transactional
class RecordFacadeTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    RecordFacade recordFacade;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    EntityManager entityManager;

    @Test
    @DisplayName("탈퇴하는 회원의 기록만 모두 지우고 다른 회원의 기록은 남긴다")
    void deletesOnlyThatUsersRecords() {
        long leavingUserId = insertUserWithRecords();
        long otherUserId = insertUserWithRecords();

        recordFacade.deleteUserData(leavingUserId);

        assertThat(countRecords(leavingUserId)).isZero();
        assertThat(countRecords(otherUserId)).isEqualTo(2);
    }

    @Test
    @DisplayName("탈퇴 트랜잭션이 들고 있던 엔티티를 떼어 내지 않는다")
    void keepsCallersEntitiesManaged() {
        long userId = insertUserWithRecords();
        User leavingUser = entityManager.find(User.class, userId);

        recordFacade.deleteUserData(userId);

        assertThat(entityManager.contains(leavingUser)).isTrue();
        assertThat(countRecords(userId)).isZero();
    }

    @Test
    @DisplayName("기록이 없거나 이미 지웠어도 실패하지 않는다")
    void deleteIsIdempotent() {
        long userId = insertUserWithRecords();

        recordFacade.deleteUserData(userId);

        assertThatCode(() -> recordFacade.deleteUserData(userId)).doesNotThrowAnyException();
        assertThatCode(() -> recordFacade.deleteUserData(insertUser())).doesNotThrowAnyException();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("트랜잭션 밖에서 부르면 거부하고, 탈퇴가 롤백되면 기록도 남는다")
    void requiresWithdrawalTransaction() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Long userId = tx.execute(status -> insertUserWithRecords());
        try {
            assertThatThrownBy(() -> recordFacade.deleteUserData(userId))
                    .isInstanceOf(IllegalTransactionStateException.class);

            // 탈퇴 처리 중 다른 단계가 실패해 롤백되는 경우
            assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
                        recordFacade.deleteUserData(userId);
                        throw new IllegalStateException("탈퇴의 다른 단계가 실패함");
                    }))
                    .isInstanceOf(IllegalStateException.class);

            assertThat(countRecords(userId)).isEqualTo(2);
        } finally {
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM daily_records WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    private long countRecords(long userId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM daily_records WHERE user_id = ?", Long.class, userId);
    }

    private long insertUserWithRecords() {
        long userId = insertUser();
        for (String date : new String[] {"2026-12-01", "2026-12-02"}) {
            jdbcTemplate.update(
                    "INSERT INTO daily_records (user_id, record_date, mood, content, created_at, updated_at)"
                            + " VALUES (?, ?::date, 'GOOD', '산책했다', now(), now())",
                    userId,
                    date);
        }
        return userId;
    }

    // 가입 API를 거치지 않고 회원 행을 직접 넣는다 (이메일·비밀번호 없는 모양).
    private long insertUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "기록" + NICKNAMES.incrementAndGet());
    }
}
