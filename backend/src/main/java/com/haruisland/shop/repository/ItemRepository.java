package com.haruisland.shop.repository;

import com.haruisland.shop.domain.Item;
import com.haruisland.shop.domain.ItemType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ItemRepository extends JpaRepository<Item, Long> {

    /** 판매 중인 아이템. 종류별로 묶고, 종류 안에서는 넣은 순서. */
    List<Item> findByOnSaleTrueOrderByTypeAscIdAsc();

    /** 판매 중인 아이템 하나. 없거나 판매를 끝냈으면 비어 있다. */
    Optional<Item> findByIdAndOnSaleTrue(Long id);

    /** 섬 테마의 이름(asset_key). 판매를 끝낸 테마도 찾는다. 없는 아이템이나 테마가 아닌 아이템이면 비어 있다. */
    @Query("SELECT i.assetKey FROM Item i WHERE i.id = :id AND i.type = com.haruisland.shop.domain.ItemType.THEME")
    Optional<String> findThemeAssetKey(@Param("id") Long id);

    /** 그 종류들의 아이템 전부, 넣은 순서. 판매 여부와 상관없이 준다. */
    List<Item> findByTypeInOrderByIdAsc(Collection<ItemType> types);

    /** 그 종류 가운데 그 회원이 아직 갖지 않은 아이템 (뽑기에서 나올 수 있는 것). */
    @Query("SELECT i FROM Item i WHERE i.type = :type"
            + " AND NOT EXISTS (SELECT 1 FROM UserItem ui WHERE ui.userId = :userId AND ui.itemId = i.id)"
            + " ORDER BY i.id")
    List<Item> findNotOwned(@Param("userId") Long userId, @Param("type") ItemType type);
}
