package com.haruisland.shop.repository;

import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.PaymentStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {

    /** 관리자 결제 목록의 조건. 비어 있는 값은 거르지 않는다. {@code beforeId}보다 작은 id만 (다음 쪽). */
    static Specification<Payment> matching(Long userId, Collection<PaymentStatus> statuses, Long beforeId) {
        Specification<Payment> spec = (root, query, cb) -> root.get("status").in(statuses);
        if (userId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("userId"), userId));
        }
        if (beforeId != null) {
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("id"), beforeId));
        }
        return spec;
    }

    Optional<Payment> findByOrderIdAndUserId(String orderId, Long userId);

    /** 내 결제 내역. 최신순. */
    List<Payment> findTop50ByUserIdAndStatusInOrderByIdDesc(Long userId, Collection<PaymentStatus> statuses);

    /** 주문의 지금 상태. 승인을 반영하기 직전에 기록용으로 읽는다. */
    @Query("SELECT p.status FROM Payment p WHERE p.id = :id")
    Optional<PaymentStatus> findStatusById(@Param("id") Long id);

    /**
     * 주문이 READY 또는 FAILED일 때만 DONE으로 바꾸고 결제 키·승인 시각을 저장한다. 바뀐 행 수를 돌려준다 (1이면 이 요청이 처리, 0이면 이미
     * 다른 요청이 DONE으로 바꿨거나 환불 중·취소됨).
     *
     * <p>토스 승인은 트랜잭션 밖이라 두 요청이 모두 READY 확인을 통과할 수 있다. 그래서 재화를 넣기 직전에 이 UPDATE로 한 번 더 막는다.
     *
     * <p>FAILED도 바꾸는 것은 마지막 방어선이다: 토스가 이 주문·금액으로 승인했다고 확인해 준 결제는, 그 사이 우리 쪽이 실패로 적었더라도
     * 재화를 넣는 것이 맞다 (돈은 이미 나갔으므로). 부르는 쪽이 이 경우를 로그로 남긴다.
     *
     * <p>한 번의 UPDATE라 엔티티 시각 자동 기록이 돌지 않으므로 updated_at도 직접 넣는다. 영속성 컨텍스트는 비우지 않는다 (부르는 쪽은 이
     * 주문을 미리 읽어 두지 않는다).
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = com.haruisland.shop.domain.PaymentStatus.DONE,"
            + " p.paymentKey = :paymentKey, p.approvedAt = :approvedAt, p.updatedAt = :now"
            + " WHERE p.id = :id AND p.status IN (com.haruisland.shop.domain.PaymentStatus.READY,"
            + " com.haruisland.shop.domain.PaymentStatus.FAILED)")
    int markDoneIfNotProcessed(
            @Param("id") Long id,
            @Param("paymentKey") String paymentKey,
            @Param("approvedAt") Instant approvedAt,
            @Param("now") Instant now);

    /** 승인 중 탈퇴로 재화를 지급하지 못한 주문을 수동 취소 대상으로 남긴다. 충전 승인과 같은 트랜잭션에서만 부른다. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = com.haruisland.shop.domain.PaymentStatus.CANCEL_REQUIRED,"
            + " p.updatedAt = :now WHERE p.id = :id AND p.status = com.haruisland.shop.domain.PaymentStatus.DONE")
    void markCancelRequired(@Param("id") Long id, @Param("now") Instant now);

    /**
     * 주문 행을 잠그고 읽는다 (SELECT ... FOR UPDATE). 환불을 시작할 때 쓴다: 두 관리자가 동시에 환불해도 한 명만 DONE을 보고 재화를 회수한다.
     *
     * <p>잠그는 순서는 주문 행 → 지갑 행이다. 충전 승인(주문 UPDATE → 지갑)과 같은 순서라 서로 기다리며 멈추지 않는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.id = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") Long id);

    /** 주문이 DONE일 때만 REFUNDING으로 바꾼다 (환불 시작, 재화 회수와 같은 트랜잭션). */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = com.haruisland.shop.domain.PaymentStatus.REFUNDING, p.updatedAt = :now"
            + " WHERE p.id = :id AND p.status = com.haruisland.shop.domain.PaymentStatus.DONE")
    int markRefundingIfDone(@Param("id") Long id, @Param("now") Instant now);

    /** 주문이 REFUNDING일 때만 CANCELED로 바꾸고 취소 시각을 남긴다 (토스가 취소함). */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = com.haruisland.shop.domain.PaymentStatus.CANCELED,"
            + " p.canceledAt = :now, p.updatedAt = :now"
            + " WHERE p.id = :id AND p.status = com.haruisland.shop.domain.PaymentStatus.REFUNDING")
    int markCanceledIfRefunding(@Param("id") Long id, @Param("now") Instant now);

    /** 주문이 REFUNDING일 때만 DONE으로 되돌린다 (토스가 취소를 거절함). 바뀐 요청만 재화를 되돌린다. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = com.haruisland.shop.domain.PaymentStatus.DONE, p.updatedAt = :now"
            + " WHERE p.id = :id AND p.status = com.haruisland.shop.domain.PaymentStatus.REFUNDING")
    int markDoneIfRefunding(@Param("id") Long id, @Param("now") Instant now);

    /**
     * 주문이 DONE일 때만 CANCELED로 바꾸고 취소 시각을 저장한다. 토스 취소가 성공했는데 그사이 다른 요청이 거절로 되돌려 DONE이 된 주문을 바로잡을 때만
     * 쓴다 ({@code RefundRecorder.complete}).
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = com.haruisland.shop.domain.PaymentStatus.CANCELED, p.canceledAt = :now,"
            + " p.updatedAt = :now WHERE p.id = :id AND p.status = com.haruisland.shop.domain.PaymentStatus.DONE")
    int markCanceledIfDone(@Param("id") Long id, @Param("now") Instant now);

    /** 주문이 READY일 때만 FAILED로 바꾼다 (토스가 승인을 거절함). */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Payment p SET p.status = com.haruisland.shop.domain.PaymentStatus.FAILED, p.updatedAt = :now"
            + " WHERE p.id = :id AND p.status = com.haruisland.shop.domain.PaymentStatus.READY")
    int markFailedIfReady(@Param("id") Long id, @Param("now") Instant now);
}
