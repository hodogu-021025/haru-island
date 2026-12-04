package com.haruisland.shop.repository;

import com.haruisland.shop.domain.CurrencyLedger;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CurrencyLedgerRepository extends JpaRepository<CurrencyLedger, Long> {

    /** 내 지갑 화면의 최근 내역 20개 (최신순). */
    List<CurrencyLedger> findTop20ByUserIdOrderByIdDesc(Long userId);
}
