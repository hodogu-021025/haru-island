package com.haruisland.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.auth.UserSignedUpEvent;
import com.haruisland.shop.service.WalletService;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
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
 * 가입 이벤트를 받아 지갑을 만드는지 확인한다. 가입 API 대신 이벤트를 직접 발행한다 (specs/users.md).
 *
 * <p>테스트마다 트랜잭션을 열고 끝나면 롤백한다. 가입 서비스가 트랜잭션 안에서 이벤트를 발행하는 상황과 같다.
 */
@IntegrationTest
@Transactional
class WalletOnSignupTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    ApplicationEventPublisher events;

    // 지갑의 DB 동작만 볼 때는 서비스를 직접 부른다. 가입 이벤트는 섬 리스너도 함께 실행해서 결과가 섞인다.
    @Autowired
    WalletService walletService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    @DisplayName("회원이 가입하면 잔액 0인 지갑이 생기고 만든 시각이 채워진다")
    void createsWalletOnSignup() {
        clock.fixAt(Instant.parse("2026-12-03T10:00:00Z"));
        long userId = insertUser();

        publishSignup(userId);

        Map<String, Object> wallet = jdbcTemplate.queryForMap(
                "SELECT balance, created_at = TIMESTAMPTZ '2026-12-03T10:00:00Z' AS created_at_matches"
                        + " FROM wallets WHERE user_id = ?",
                userId);
        assertThat(wallet).containsEntry("balance", 0L).containsEntry("created_at_matches", true);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("같은 회원에게 지갑을 두 번 만들면 실패하고, 기존 잔액은 0으로 덮이지 않는다")
    void secondWalletFailsWithoutResettingBalance() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Long userId = tx.execute(status -> insertUser());
        try {
            tx.executeWithoutResult(status -> walletService.createWallet(userId));
            jdbcTemplate.update("UPDATE wallets SET balance = 500 WHERE user_id = ?", userId);

            assertThatThrownBy(() -> tx.executeWithoutResult(status -> walletService.createWallet(userId)))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThat(jdbcTemplate.queryForObject("SELECT balance FROM wallets WHERE user_id = ?", Long.class, userId))
                    .isEqualTo(500L);
        } finally {
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("트랜잭션 밖에서 발행된 가입 이벤트로는 지갑을 만들지 않는다 (가입과 같은 트랜잭션이어야 함)")
    void requiresSignupTransaction() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Long userId = tx.execute(status -> insertUser());
        try {
            assertThatThrownBy(() -> publishSignup(userId)).isInstanceOf(IllegalTransactionStateException.class);
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT count(*) FROM wallets WHERE user_id = ?", Long.class, userId))
                    .isZero();
        } finally {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("지갑 리스너가 실패하면 같은 트랜잭션의 회원 생성도 함께 취소된다")
    void signupRollsBackWhenWalletFails() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        String nickname = nextNickname();

        // 가입 서비스처럼 한 트랜잭션 안에서 회원을 넣고 가입 이벤트를 발행한다.
        // 지갑을 SQL로 미리 넣어 두어 리스너의 INSERT가 DB의 wallets 기본 키 위반으로 실패하게 한다.
        // (JPA로 미리 만들면 영속성 컨텍스트가 먼저 중복을 잡아서 DB 제약까지 가지 않는다.)
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
                    long userId = insertUser(nickname);
                    jdbcTemplate.update(
                            "INSERT INTO wallets (user_id, balance, created_at, updated_at) VALUES (?, 0, now(), now())",
                            userId);
                    publishSignup(userId);
                }))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("wallets_pkey");

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users WHERE nickname = ?", Long.class, nickname))
                .isZero();
    }

    @Test
    @DisplayName("DB가 없는 회원의 지갑을 막는다")
    void rejectsUnknownUser() {
        assertThatThrownBy(() -> walletService.createWallet(Long.MAX_VALUE))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_wallets_user_id");
    }

    @Test
    @DisplayName("DB가 잔액이 음수가 되는 것을 막는다")
    void balanceCannotBeNegative() {
        long userId = insertUser();
        publishSignup(userId);

        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE wallets SET balance = -1 WHERE user_id = ?", userId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_wallets_balance");
    }

    // 가입 API를 거치지 않고 회원 행을 직접 넣는다. 제약이 가장 적은 "구글로만 가입한 회원" 모양 (이메일·비밀번호 없음).
    private long insertUser() {
        return insertUser(nextNickname());
    }

    private long insertUser(String nickname) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                nickname);
    }

    private static String nextNickname() {
        return "지갑" + NICKNAMES.incrementAndGet();
    }

    // 가입 서비스가 회원을 저장한 직후 발행하는 이벤트. 섬 리스너도 함께 실행된다.
    private void publishSignup(long userId) {
        events.publishEvent(new UserSignedUpEvent(userId, "하루"));
    }
}
