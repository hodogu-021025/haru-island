package com.haruisland.shop.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.shop.dto.RefundRequest;
import com.haruisland.shop.dto.RefundResponse;
import com.haruisland.shop.service.RefundService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 결제 처리. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. 환불은 조치 이력에 남는다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/payments")
public class AdminPaymentController {

    private final RefundService refundService;

    /** 재화 충전 결제를 환불한다 (재화 회수 포함). 토스 결과를 몰라 REFUNDING이면 같은 요청을 다시 보내 이어서 처리한다. */
    @PostMapping("/{id}/refund")
    RefundResponse refund(
            @AuthenticationPrincipal AuthUser admin, @PathVariable Long id, @Valid @RequestBody RefundRequest request) {
        return refundService.refund(admin.userId(), id, request.reason().strip());
    }
}
