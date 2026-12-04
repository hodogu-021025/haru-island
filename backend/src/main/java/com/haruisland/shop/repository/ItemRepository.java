package com.haruisland.shop.repository;

import com.haruisland.shop.domain.Item;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ItemRepository extends JpaRepository<Item, Long> {

    /** 판매 중인 아이템. 종류별로 묶고, 종류 안에서는 넣은 순서. */
    List<Item> findByOnSaleTrueOrderByTypeAscIdAsc();
}
