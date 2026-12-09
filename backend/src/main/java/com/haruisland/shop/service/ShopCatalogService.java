package com.haruisland.shop.service;

import com.haruisland.shop.dto.CurrencyPackageListResponse;
import com.haruisland.shop.dto.CurrencyPackageResponse;
import com.haruisland.shop.dto.ItemListResponse;
import com.haruisland.shop.dto.ItemResponse;
import com.haruisland.shop.repository.CurrencyPackageRepository;
import com.haruisland.shop.repository.ItemRepository;
import com.haruisland.shop.repository.UserItemRepository;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 상점 진열대: 판매 중인 패키지와 아이템 목록. */
@Service
@RequiredArgsConstructor
public class ShopCatalogService {

    private final CurrencyPackageRepository currencyPackageRepository;
    private final ItemRepository itemRepository;
    private final UserItemRepository userItemRepository;

    @Transactional(readOnly = true)
    public CurrencyPackageListResponse listPackages() {
        return new CurrencyPackageListResponse(currencyPackageRepository.findByOnSaleTrueOrderByPriceAscIdAsc().stream()
                .map(CurrencyPackageResponse::from)
                .toList());
    }

    /** 섬 테마 아이템의 이름(asset_key, 예: sunset). 판매를 끝낸 테마도 이름을 준다. 없는 아이템이나 테마가 아닌 아이템이면 null. */
    @Transactional(readOnly = true)
    public String themeName(Long themeItemId) {
        return itemRepository.findThemeAssetKey(themeItemId).orElse(null);
    }

    /** 판매 중인 아이템과, 그중 그 회원이 이미 가진 것 표시. */
    @Transactional(readOnly = true)
    public ItemListResponse listItems(Long userId) {
        Set<Long> ownedItemIds = userItemRepository.findItemIdsByUserId(userId);
        return new ItemListResponse(itemRepository.findByOnSaleTrueOrderByTypeAscIdAsc().stream()
                .map(item -> ItemResponse.of(item, ownedItemIds.contains(item.getId())))
                .toList());
    }
}
