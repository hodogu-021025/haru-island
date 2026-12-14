package com.haruisland.shop.repository;

import com.haruisland.shop.domain.Wallet;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    /**
     * 지갑 행을 잠그고 읽는다 (SELECT ... FOR UPDATE). 트랜잭션이 끝날 때까지 같은 지갑을 바꾸려는 다른 요청은 기다린다.
     *
     * <p>두 탭에서 동시에 사도 잔액 확인과 차감 사이에 다른 요청이 끼어들지 못해, 잔액이 음수가 되거나 같은 아이템을 두 번 사지 않는다.
     *
     * <p><b>이 잠금을 빼면 안 된다.</b> 잠금이 없으면 두 요청이 같은 잔액을 읽고 둘 다 성공한다 (잔액 50으로 50짜리 두 개를 사고 잔액 0).
     * JPA가 계산한 값({@code balance = 0})을 그대로 쓰므로 {@code wallets.balance >= 0} CHECK로는 막지 못한다. 충전·환불처럼 잔액을 바꾸는
     * 다른 기능도 이 메서드로 지갑을 읽는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM Wallet w WHERE w.userId = :userId")
    Optional<Wallet> findByUserIdForUpdate(@Param("userId") Long userId);
}
