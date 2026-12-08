package com.haruisland.shop.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.shop.domain.PaymentStatus;
import com.haruisland.shop.dto.AdminPaymentListResponse;
import com.haruisland.shop.dto.RefundRequest;
import com.haruisland.shop.dto.RefundResponse;
import com.haruisland.shop.service.AdminPaymentService;
import com.haruisland.shop.service.RefundService;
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

/** 관리자 결제 목록과 환불. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. 환불은 조치 이력에 남는다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/payments")
public class AdminPaymentController {

    private final AdminPaymentService adminPaymentService;
    private final RefundService refundService;

    /**
     * 결제 목록, 최근 것부터. 다음 쪽은 받은 마지막 id를 {@code before}로 넘긴다.
     *
     * @param status 이 상태만. 주지 않으면 결제창만 열고 끝낸 주문(READY)은 뺀다
     */
    @GetMapping
    AdminPaymentListResponse list(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return adminPaymentService.list(userId, status, before, size);
    }

    /** 재화 충전 결제를 환불한다 (재화 회수 포함). 토스 결과를 몰라 REFUNDING이면 같은 요청을 다시 보내 이어서 처리한다. */
    @PostMapping("/{id}/refund")
    RefundResponse refund(
            @AuthenticationPrincipal AuthUser admin, @PathVariable Long id, @Valid @RequestBody RefundRequest request) {
        return refundService.refund(admin.userId(), id, request.reason().strip());
    }
}
