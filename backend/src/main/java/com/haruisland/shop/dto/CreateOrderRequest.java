package com.haruisland.shop.dto;

import jakarta.validation.constraints.NotNull;

/** 충전 주문 만들기. 금액은 받지 않고 서버가 패키지에서 정한다. */
public record CreateOrderRequest(@NotNull Long packageId) {}
