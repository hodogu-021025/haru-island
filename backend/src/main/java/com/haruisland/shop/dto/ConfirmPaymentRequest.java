package com.haruisland.shop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 결제 승인 요청. 토스가 성공 주소(successUrl)에 붙여 준 값을 그대로 보낸다.
 *
 * <p>{@code amount}는 사용자가 주소를 고쳐 바꿀 수 있으므로, 서버는 주문에 저장한 금액과 같은지 확인만 하고 이 값으로 처리하지 않는다.
 */
public record ConfirmPaymentRequest(
        @NotBlank @Size(max = 200) String paymentKey,
        @NotBlank @Size(max = 64) String orderId,
        @NotNull Long amount) {}
