package com.haruisland.shop.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.shop.dto.OwnedItemListResponse;
import com.haruisland.shop.service.OwnedItemService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 내 아이템. */
@RestController
@RequiredArgsConstructor
public class OwnedItemController {

    private final OwnedItemService ownedItemService;

    /** 내가 가진 아이템 전부 (최근에 산 것부터). */
    @GetMapping("/api/me/items")
    OwnedItemListResponse listMyItems(@AuthenticationPrincipal AuthUser user) {
        return ownedItemService.listMine(user.userId());
    }
}
