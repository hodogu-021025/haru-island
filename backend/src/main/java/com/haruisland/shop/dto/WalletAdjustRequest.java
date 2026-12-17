package com.haruisland.shop.dto;

import com.haruisland.common.validation.NotBlankText;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * 관리자 재화 지급·회수. 사유는 조치 이력에 남는다.
 *
 * <p>수량을 {@code Long}으로 받으면 JSON 파서가 {@code 1.5}를 말없이 {@code 1}로 잘라 적은 수량과 다르게 지급된다. 그래서 소수로 받아 소수점이 있으면
 * 400으로 거절한다.
 */
public record WalletAdjustRequest(
        @NotNull(message = "재화 수량을 적어 주세요")
        @Digits(integer = 7, fraction = 0, message = "재화 수량은 정수로 적어 주세요")
        @Min(value = 1, message = "재화 수량은 1 이상이어야 합니다")
        @Max(value = 1_000_000, message = "재화 수량은 1,000,000 이하로 적어 주세요")
        BigDecimal amount,

        @NotBlankText(message = "사유를 적어 주세요") @Size(max = 200, message = "사유는 200자 이하로 적어 주세요")
        String reason,

        UUID requestId) {

    /** 검사를 통과한 수량 (1~1,000,000 정수). */
    public long amountValue() {
        return amount.longValueExact();
    }
}
