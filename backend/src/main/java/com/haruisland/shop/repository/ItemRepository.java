package com.haruisland.shop.repository;

import com.haruisland.shop.domain.Item;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ItemRepository extends JpaRepository<Item, Long> {

    /** 판매 중인 아이템. 종류별로 묶고, 종류 안에서는 넣은 순서. */
    List<Item> findByOnSaleTrueOrderByTypeAscIdAsc();

    /** 판매 중인 아이템 하나. 없거나 판매를 끝냈으면 비어 있다. */
    Optional<Item> findByIdAndOnSaleTrue(Long id);
}
