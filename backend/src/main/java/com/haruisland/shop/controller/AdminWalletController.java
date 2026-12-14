package com.haruisland.shop.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.shop.dto.AdminWalletDetailResponse;
import com.haruisland.shop.dto.AdminWalletResponse;
import com.haruisland.shop.dto.WalletAdjustRequest;
import com.haruisland.shop.service.AdminWalletService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 회원 재화 보기와 지급·회수. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. 지급·회수는 조치 이력에 남는다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/members/{id}/wallet")
public class AdminWalletController {

    private final AdminWalletService adminWalletService;

    /** 잔액과 재화 내역, 최근 것부터. 다음 쪽은 받은 마지막 내역 id를 {@code before}로 넘긴다. 지갑이 없으면(없는 회원, 탈퇴한 회원) 404. */
    @GetMapping
    AdminWalletDetailResponse detail(
            @PathVariable Long id,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return adminWalletService.detail(id, before, size);
    }

    @PostMapping("/grant")
    AdminWalletResponse grant(
            @AuthenticationPrincipal AuthUser admin,
            @PathVariable Long id,
            @Valid @RequestBody WalletAdjustRequest request) {
        return adminWalletService.grant(
                admin.userId(), id, request.amountValue(), request.reason().strip(), request.requestId());
    }

    /** 잔액보다 많이 회수하면 {@code 409 INSUFFICIENT_BALANCE} (잔액은 0 밑으로 내려가지 않는다). */
    @PostMapping("/revoke")
    AdminWalletResponse revoke(
            @AuthenticationPrincipal AuthUser admin,
            @PathVariable Long id,
            @Valid @RequestBody WalletAdjustRequest request) {
        return adminWalletService.revoke(
                admin.userId(), id, request.amountValue(), request.reason().strip(), request.requestId());
    }
}
