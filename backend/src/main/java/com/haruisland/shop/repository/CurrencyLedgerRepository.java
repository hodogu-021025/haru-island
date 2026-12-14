package com.haruisland.shop.repository;

import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.LedgerReason;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CurrencyLedgerRepository extends JpaRepository<CurrencyLedger, Long> {

    /** 내 지갑 화면의 최근 내역 20개 (최신순). */
    List<CurrencyLedger> findTop20ByUserIdOrderByIdDesc(Long userId);

    /** 관리자 회원 재화 보기: 최근 것부터. */
    List<CurrencyLedger> findByUserIdOrderByIdDesc(Long userId, Limit limit);

    /** 관리자 회원 재화 보기: {@code beforeId}보다 오래된 것, 최근 것부터 (다음 쪽). */
    List<CurrencyLedger> findByUserIdAndIdLessThanOrderByIdDesc(Long userId, Long beforeId, Limit limit);

    /**
     * 한 결제의 이 사유 내역 수. 환불을 되돌린 횟수(REFUND_ROLLBACK)를 센다. 회원 id를 함께 걸어 회원별 인덱스({@code user_id, id})를 쓴다
     * ({@code payment_id}에는 인덱스가 없다).
     */
    long countByUserIdAndPaymentIdAndReason(Long userId, Long paymentId, LedgerReason reason);
}
