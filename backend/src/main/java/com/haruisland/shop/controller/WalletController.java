package com.haruisland.shop.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.shop.dto.WalletResponse;
import com.haruisland.shop.service.WalletService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 내 지갑. */
@RestController
@RequiredArgsConstructor
public class WalletController {

    private final WalletService walletService;

    /** 내 잔액과 최근 재화 내역. */
    @GetMapping("/api/me/wallet")
    WalletResponse getMyWallet(@AuthenticationPrincipal AuthUser user) {
        return walletService.getMyWallet(user.userId());
    }
}
