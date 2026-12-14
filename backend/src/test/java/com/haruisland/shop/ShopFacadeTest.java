package com.haruisland.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.auth.domain.User;
import com.haruisland.shop.service.WalletService;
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

/** 탈퇴 때 상점 데이터(지갑·보유 아이템)를 지우는 입구를 확인한다. 테스트마다 트랜잭션을 열고 끝나면 롤백한다 (탈퇴 서비스가 트랜잭션 안에서 부르는 상황). */
@IntegrationTest
@Transactional
class ShopFacadeTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    ShopFacade shopFacade;

    // 지갑만 만들려고 서비스를 직접 부른다. 가입 이벤트는 섬 리스너도 함께 실행한다.
    @Autowired
    WalletService walletService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    EntityManager entityManager;

    @Test
    @DisplayName("탈퇴하는 회원의 지갑만 지우고 다른 회원의 지갑은 남긴다")
    void deletesOnlyThatUsersWallet() {
        long leavingUserId = insertUserWithWallet();
        long otherUserId = insertUserWithWallet();

        shopFacade.deleteUserData(leavingUserId);

        assertThat(countWallets(leavingUserId)).isZero();
        assertThat(countWallets(otherUserId)).isOne();
    }

    @Test
    @DisplayName("탈퇴하는 회원의 보유 아이템도 지우고, 재화 내역은 남긴다")
    void deletesOwnedItemsButKeepsLedger() {
        long leavingUserId = insertUserWithWallet();
        long otherUserId = insertUserWithWallet();
        long sunsetId = jdbcTemplate.queryForObject(
                "SELECT id FROM items WHERE type = 'THEME' AND asset_key = 'sunset'", Long.class);
        // 구매한 것처럼 보유 아이템과 재화 내역을 SQL로 넣는다.
        for (long userId : new long[] {leavingUserId, otherUserId}) {
            jdbcTemplate.update(
                    "INSERT INTO user_items (user_id, item_id, created_at, updated_at) VALUES (?, ?, now(), now())",
                    userId,
                    sunsetId);
            jdbcTemplate.update(
                    "INSERT INTO currency_ledger (user_id, amount, reason, item_id, created_at, updated_at)"
                            + " VALUES (?, -50, 'PURCHASE', ?, now(), now())",
                    userId,
                    sunsetId);
        }

        shopFacade.deleteUserData(leavingUserId);

        assertThat(count("user_items", leavingUserId)).isZero();
        assertThat(count("currency_ledger", leavingUserId)).isOne();
        assertThat(count("user_items", otherUserId)).isOne();
    }

    @Test
    @DisplayName("탈퇴 트랜잭션이 들고 있던 엔티티를 떼어 내지 않는다 (지운 뒤에도 회원을 바꿀 수 있음)")
    void keepsCallersEntitiesManaged() {
        long userId = insertUserWithWallet();
        jdbcTemplate.update(
                "INSERT INTO user_items (user_id, item_id, created_at, updated_at)"
                        + " SELECT ?, id, now(), now() FROM items WHERE type = 'THEME' AND asset_key = 'sunset'",
                userId);
        // 탈퇴 서비스처럼 회원 엔티티를 먼저 읽어 둔다.
        User leavingUser = entityManager.find(User.class, userId);

        shopFacade.deleteUserData(userId);

        assertThat(entityManager.contains(leavingUser)).isTrue();
        assertThat(count("user_items", userId)).isZero();
    }

    @Test
    @DisplayName("지갑이 없거나 이미 지웠어도 실패하지 않는다")
    void deleteIsIdempotent() {
        long userId = insertUserWithWallet();
        long userWithoutWallet = insertUser();

        shopFacade.deleteUserData(userId);

        assertThatCode(() -> shopFacade.deleteUserData(userId)).doesNotThrowAnyException();
        assertThatCode(() -> shopFacade.deleteUserData(userWithoutWallet)).doesNotThrowAnyException();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("트랜잭션 밖에서 부르면 거부하고, 탈퇴가 롤백되면 지갑도 남는다")
    void requiresWithdrawalTransaction() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Long userId = tx.execute(status -> insertUserWithWallet());
        try {
            assertThatThrownBy(() -> shopFacade.deleteUserData(userId))
                    .isInstanceOf(IllegalTransactionStateException.class);

            // 탈퇴 처리 중 다른 단계가 실패해 롤백되는 경우
            assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
                        shopFacade.deleteUserData(userId);
                        throw new IllegalStateException("탈퇴의 다른 단계가 실패함");
                    }))
                    .isInstanceOf(IllegalStateException.class);

            assertThat(countWallets(userId)).isOne();
        } finally {
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    // 표 이름은 이 파일의 상수만 넘긴다.
    private long count(String table, long userId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table + " WHERE user_id = ?", Long.class, userId);
    }

    private long countWallets(long userId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM wallets WHERE user_id = ?", Long.class, userId);
    }

    @Test
    @DisplayName("잔액은 지갑의 값을 주고, 지갑이 없으면 0이다")
    void balanceOf() {
        long userId = insertUserWithWallet();
        // 지갑을 DB에 쓴 뒤 잔액을 바꾸고, 같은 트랜잭션에 남은 지갑 엔티티(잔액 0)를 비워 DB의 값을 읽게 한다.
        entityManager.flush();
        jdbcTemplate.update("UPDATE wallets SET balance = 120 WHERE user_id = ?", userId);
        entityManager.clear();
        long noWallet = insertUser();

        assertThat(shopFacade.balanceOf(userId)).isEqualTo(120);
        assertThat(shopFacade.balanceOf(noWallet)).isZero();
    }

    private long insertUserWithWallet() {
        long userId = insertUser();
        walletService.createWallet(userId);
        return userId;
    }

    // 가입 API를 거치지 않고 회원 행을 직접 넣는다. 제약이 가장 적은 "구글로만 가입한 회원" 모양 (이메일·비밀번호 없음).
    private long insertUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "상점" + NICKNAMES.incrementAndGet());
    }
}
