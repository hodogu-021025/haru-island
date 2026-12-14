package com.haruisland.shop.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * 회원 한 명의 재화 지갑. 기본 키가 회원 id라서 한 사람에게 지갑은 하나뿐이다.
 *
 * <p>잔액은 재화 내역(currency_ledger)과 같은 트랜잭션에서만 바꾼다.
 */
@Entity
@Table(name = "wallets")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Wallet extends BaseTimeEntity implements Persistable<Long> {

    @Id
    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false)
    private long balance;

    private Wallet(Long userId) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.balance = 0;
    }

    /** 회원가입 때 만드는 빈 지갑 (잔액 0). */
    public static Wallet emptyFor(Long userId) {
        return new Wallet(userId);
    }

    public boolean canAfford(long price) {
        return balance >= price;
    }

    /**
     * 재화를 쓴다. 부르기 전에 {@link #canAfford}로 확인하고, 같은 트랜잭션에서 재화 내역(currency_ledger)도 함께 남긴다.
     *
     * @throws IllegalStateException 잔액이 모자랄 때 (호출하는 쪽의 버그)
     */
    public void spend(long amount) {
        if (amount <= 0 || !canAfford(amount)) {
            throw new IllegalStateException("쓸 수 없는 재화 수량: " + amount);
        }
        this.balance -= amount;
    }

    /** 재화를 넣는다 (충전 등). 같은 트랜잭션에서 재화 내역(currency_ledger)도 함께 남긴다. */
    public void charge(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("넣을 수 없는 재화 수량: " + amount);
        }
        this.balance = Math.addExact(balance, amount);
    }

    @Override
    public Long getId() {
        return userId;
    }

    /**
     * id를 직접 정하는 엔티티라서 Spring Data가 새 엔티티인지 스스로 알 수 없다. 이걸 알려 주지 않으면 save()가 INSERT 대신 merge를 해서,
     * 이미 지갑이 있는 회원에게 다시 만들면 <b>기존 잔액이 0으로 덮어써진다.</b> 아직 저장되지 않아 만든 시각이 없으면 새 지갑으로 보고
     * INSERT하게 해서, 같은 회원에게 두 번 만들면 기본 키 위반으로 실패하게 한다.
     */
    @Override
    public boolean isNew() {
        return getCreatedAt() == null;
    }
}
