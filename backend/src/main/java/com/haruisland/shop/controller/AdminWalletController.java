package com.haruisland.shop.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.shop.dto.AdminWalletResponse;
import com.haruisland.shop.dto.WalletAdjustRequest;
import com.haruisland.shop.service.AdminWalletService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 재화 지급·회수. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. 모두 조치 이력에 남는다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/members/{id}/wallet")
public class AdminWalletController {

    private final AdminWalletService adminWalletService;

    @PostMapping("/grant")
    AdminWalletResponse grant(
            @AuthenticationPrincipal AuthUser admin,
            @PathVariable Long id,
            @Valid @RequestBody WalletAdjustRequest request) {
        return adminWalletService.grant(
                admin.userId(), id, request.amountValue(), request.reason().strip());
    }

    /** 잔액보다 많이 회수하면 {@code 409 INSUFFICIENT_BALANCE} (잔액은 0 밑으로 내려가지 않는다). */
    @PostMapping("/revoke")
    AdminWalletResponse revoke(
            @AuthenticationPrincipal AuthUser admin,
            @PathVariable Long id,
            @Valid @RequestBody WalletAdjustRequest request) {
        return adminWalletService.revoke(
                admin.userId(), id, request.amountValue(), request.reason().strip());
    }
}
