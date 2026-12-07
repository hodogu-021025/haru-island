package com.haruisland.shop.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 재화 충전 주문 하나. 금액과 재화 수량은 주문을 만들 때 패키지에서 복사해 두고, 승인할 때는 이 값만 믿는다.
 *
 * <p>상태는 엔티티 메서드가 아니라 {@code PaymentRepository}의 조건부 UPDATE(READY일 때만)로 바꾼다. 두 요청이 거의 동시에 승인해도
 * 하나만 바뀌게 하기 위해서다 (specs/shop.md "재화 충전").
 */
@Entity
@Table(name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 토스에 넘기는 주문 번호. 추측할 수 없는 무작위 값. */
    @Column(name = "order_id", nullable = false, updatable = false, length = 64)
    private String orderId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "package_id", nullable = false, updatable = false)
    private Long packageId;

    /** 결제 금액 (원). */
    @Column(nullable = false, updatable = false)
    private long amount;

    /** 승인되면 지갑에 넣을 재화 수량. */
    @Column(name = "currency_amount", nullable = false, updatable = false)
    private long currencyAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    /** 토스가 승인 때 준 결제 키. 환불(결제 취소)할 때 쓴다. */
    @Column(name = "payment_key", length = 200)
    private String paymentKey;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    private Payment(String orderId, Long userId, CurrencyPackage currencyPackage) {
        this.orderId = Objects.requireNonNull(orderId, "orderId");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.packageId = currencyPackage.getId();
        this.amount = currencyPackage.getPrice();
        this.currencyAmount = currencyPackage.getCurrencyAmount();
        this.status = PaymentStatus.READY;
    }

    /** 패키지를 사는 새 주문 (READY). */
    public static Payment ready(String orderId, Long userId, CurrencyPackage currencyPackage) {
        return new Payment(orderId, userId, currencyPackage);
    }
}
