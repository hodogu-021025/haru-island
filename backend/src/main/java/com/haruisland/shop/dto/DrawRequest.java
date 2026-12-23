package com.haruisland.shop.dto;

import com.haruisland.shop.domain.DrawType;
import jakarta.validation.constraints.NotNull;

/**
 * 캐릭터·펫 뽑기.
 *
 * @param type 뽑을 종류
 * @param expectedPrice 화면이 확인한 가격. 지금 가격과 다르면 뽑지 않고 409 CONFLICT
 */
public record DrawRequest(
        @NotNull(message = "뽑을 종류를 골라 주세요") DrawType type,
        @NotNull(message = "가격을 확인해 주세요") Long expectedPrice) {}
