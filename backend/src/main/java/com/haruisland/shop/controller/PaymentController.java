package com.haruisland.shop.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.shop.dto.ChargeResponse;
import com.haruisland.shop.dto.ConfirmPaymentRequest;
import com.haruisland.shop.dto.CreateOrderRequest;
import com.haruisland.shop.dto.OrderResponse;
import com.haruisland.shop.dto.PaymentListResponse;
import com.haruisland.shop.service.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 재화 충전 (토스 테스트 결제). 로그인한 회원만 쓸 수 있다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    /** 충전 주문 만들기. 프론트는 응답 값으로 토스 결제위젯을 연다. */
    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    OrderResponse createOrder(@Valid @RequestBody CreateOrderRequest request, @AuthenticationPrincipal AuthUser user) {
        return paymentService.createOrder(user.userId(), request.packageId());
    }

    /** 결제 승인과 재화 지급. 토스 성공 주소에 붙어 온 paymentKey·orderId·amount를 그대로 보낸다. */
    @PostMapping("/confirm")
    ChargeResponse confirm(@Valid @RequestBody ConfirmPaymentRequest request, @AuthenticationPrincipal AuthUser user) {
        return paymentService.confirm(user.userId(), request);
    }

    /** 내 결제 내역. */
    @GetMapping("/me")
    PaymentListResponse listMine(@AuthenticationPrincipal AuthUser user) {
        return paymentService.listMine(user.userId());
    }
}
