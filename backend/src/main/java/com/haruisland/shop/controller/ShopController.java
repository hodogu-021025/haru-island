package com.haruisland.shop.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.shop.dto.CurrencyPackageListResponse;
import com.haruisland.shop.dto.ItemListResponse;
import com.haruisland.shop.dto.PurchaseResponse;
import com.haruisland.shop.service.PurchaseService;
import com.haruisland.shop.service.ShopCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 상점 진열대. 로그인한 회원만 볼 수 있다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shop")
public class ShopController {

    private final ShopCatalogService shopCatalogService;
    private final PurchaseService purchaseService;

    /** 재화 충전 패키지 목록. */
    @GetMapping("/packages")
    CurrencyPackageListResponse listPackages() {
        return shopCatalogService.listPackages();
    }

    /** 아이템 목록 (내가 가진 것 표시). */
    @GetMapping("/items")
    ItemListResponse listItems(@AuthenticationPrincipal AuthUser user) {
        return shopCatalogService.listItems(user.userId());
    }

    /** 재화로 아이템 사기. 성공하면 남은 재화를 돌려준다. */
    @PostMapping("/items/{itemId}/purchase")
    PurchaseResponse purchase(
            @PathVariable Long itemId,
            @RequestParam(required = false) Long expectedPrice,
            @AuthenticationPrincipal AuthUser user) {
        return purchaseService.purchase(user.userId(), itemId, expectedPrice);
    }
}
