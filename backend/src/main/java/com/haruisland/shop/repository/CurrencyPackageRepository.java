package com.haruisland.shop.repository;

import com.haruisland.shop.domain.CurrencyPackage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CurrencyPackageRepository extends JpaRepository<CurrencyPackage, Long> {

    /** 판매 중인 패키지. 싼 것부터. */
    List<CurrencyPackage> findByOnSaleTrueOrderByPriceAscIdAsc();

    Optional<CurrencyPackage> findByIdAndOnSaleTrue(Long id);
}
