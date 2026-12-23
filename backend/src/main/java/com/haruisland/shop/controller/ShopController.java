package com.haruisland.shop.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.shop.dto.CurrencyPackageListResponse;
import com.haruisland.shop.dto.DrawListResponse;
import com.haruisland.shop.dto.DrawRequest;
import com.haruisland.shop.dto.DrawResponse;
import com.haruisland.shop.dto.ItemListResponse;
import com.haruisland.shop.dto.PurchaseResponse;
import com.haruisland.shop.service.AvatarDrawService;
import com.haruisland.shop.service.PurchaseService;
import com.haruisland.shop.service.ShopCatalogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
    private final AvatarDrawService avatarDrawService;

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

    /** 뽑기에서 나오는 캐릭터·펫 (내가 가진 것 표시)과 한 번 뽑는 값. */
    @GetMapping("/draws")
    DrawListResponse listDraws(@AuthenticationPrincipal AuthUser user) {
        return avatarDrawService.list(user.userId());
    }

    /** 캐릭터나 펫 하나 뽑기. 아직 갖지 않은 것 가운데 하나가 같은 확률로 나온다. */
    @PostMapping("/draws")
    DrawResponse draw(@Valid @RequestBody DrawRequest request, @AuthenticationPrincipal AuthUser user) {
        return avatarDrawService.draw(user.userId(), request.type(), request.expectedPrice());
    }
}
