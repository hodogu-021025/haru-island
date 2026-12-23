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
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 재화 내역 한 줄. 추가만 하고 고치거나 지우지 않으므로 값을 바꾸는 메서드가 없다. */
@Entity
@Table(name = "currency_ledger")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CurrencyLedger extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    /** 변화량. 충전·지급은 +, 구매·회수는 -. */
    @Column(nullable = false, updatable = false)
    private long amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private LedgerReason reason;

    @Column(name = "payment_id", updatable = false)
    private Long paymentId;

    @Column(name = "item_id", updatable = false)
    private Long itemId;

    @Column(name = "admin_action_id", updatable = false)
    private Long adminActionId;

    private CurrencyLedger(Long userId, long amount, LedgerReason reason) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.amount = amount;
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    /** 충전 결제가 승인되어 재화가 들어온 기록. */
    public static CurrencyLedger charge(Payment payment) {
        CurrencyLedger ledger =
                new CurrencyLedger(payment.getUserId(), payment.getCurrencyAmount(), LedgerReason.CHARGE);
        ledger.paymentId = payment.getId();
        return ledger;
    }

    /** 환불하면서 그 결제로 충전한 재화를 회수한 기록. */
    public static CurrencyLedger refund(Payment payment) {
        CurrencyLedger ledger =
                new CurrencyLedger(payment.getUserId(), -payment.getCurrencyAmount(), LedgerReason.REFUND);
        ledger.paymentId = payment.getId();
        return ledger;
    }

    /** 토스가 취소를 거절해서, 환불 때 회수한 재화를 되돌린 기록. */
    public static CurrencyLedger refundRollback(Payment payment) {
        CurrencyLedger ledger =
                new CurrencyLedger(payment.getUserId(), payment.getCurrencyAmount(), LedgerReason.REFUND_ROLLBACK);
        ledger.paymentId = payment.getId();
        return ledger;
    }

    /** 관리자가 사유를 적고 재화를 넣어 준 기록. 어떤 조치였는지 조치 이력 id로 잇는다. */
    public static CurrencyLedger adminGrant(Long userId, long amount, Long adminActionId) {
        CurrencyLedger ledger = new CurrencyLedger(userId, amount, LedgerReason.ADMIN_GRANT);
        ledger.adminActionId = Objects.requireNonNull(adminActionId, "adminActionId");
        return ledger;
    }

    /** 관리자가 사유를 적고 재화를 거둬 간 기록. 어떤 조치였는지 조치 이력 id로 잇는다. */
    public static CurrencyLedger adminRevoke(Long userId, long amount, Long adminActionId) {
        CurrencyLedger ledger = new CurrencyLedger(userId, -amount, LedgerReason.ADMIN_REVOKE);
        ledger.adminActionId = Objects.requireNonNull(adminActionId, "adminActionId");
        return ledger;
    }

    /** 아이템을 사서 재화가 빠져나간 기록. */
    public static CurrencyLedger purchase(Long userId, Item item) {
        CurrencyLedger ledger = new CurrencyLedger(userId, -item.getPrice(), LedgerReason.PURCHASE);
        ledger.itemId = item.getId();
        return ledger;
    }

    /** 캐릭터·펫을 뽑아서 재화가 빠져나간 기록. */
    public static CurrencyLedger draw(Long userId, Item item, long price) {
        CurrencyLedger ledger = new CurrencyLedger(userId, -price, LedgerReason.DRAW);
        ledger.itemId = item.getId();
        return ledger;
    }
}
