package com.haruisland.shop.repository;

import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.PaymentStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByOrderIdAndUserId(String orderId, Long userId);

    /** 내 결제 내역. 최신순. */
    List<Payment> findTop50ByUserIdAndStatusInOrderByIdDesc(Long userId, Collection<PaymentStatus> statuses);

    /**
     * 주문이 READY일 때만 DONE으로 바꾸고 결제 키·승인 시각을 저장한다. 바뀐 행 수를 돌려준다 (1이면 이 요청이 처리, 0이면 이미 다른 요청이
     * 처리함).
     *
     * <p>토스 승인은 트랜잭션 밖이라 두 요청이 모두 READY 확인을 통과할 수 있다. 그래서 재화를 넣기 직전에 이 UPDATE로 한 번 더 막는다.
     * 한 번의 UPDATE라 엔티티 시각 자동 기록이 돌지 않으므로 updated_at도 직접 넣는다. 영속성 컨텍스트는 비우지 않는다 (부르는 쪽은 이
     * 주문을 미리 읽어 두지 않는다).
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = com.haruisland.shop.domain.PaymentStatus.DONE,"
            + " p.paymentKey = :paymentKey, p.approvedAt = :approvedAt, p.updatedAt = :now"
            + " WHERE p.id = :id AND p.status = com.haruisland.shop.domain.PaymentStatus.READY")
    int markDoneIfReady(
            @Param("id") Long id,
            @Param("paymentKey") String paymentKey,
            @Param("approvedAt") Instant approvedAt,
            @Param("now") Instant now);

    /** 주문이 READY일 때만 FAILED로 바꾼다 (토스가 승인을 거절함). */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = com.haruisland.shop.domain.PaymentStatus.FAILED, p.updatedAt = :now"
            + " WHERE p.id = :id AND p.status = com.haruisland.shop.domain.PaymentStatus.READY")
    int markFailedIfReady(@Param("id") Long id, @Param("now") Instant now);
}
