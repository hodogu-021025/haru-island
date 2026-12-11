package com.haruisland.shop.dto;

import com.haruisland.common.validation.NotBlankText;
import jakarta.validation.constraints.Size;

/** 관리자 환불. 사유는 조치 이력에 남는다 (토스에는 보내지 않음). */
public record RefundRequest(
        @NotBlankText(message = "환불 사유를 적어 주세요") @Size(max = 200, message = "환불 사유는 200자 이하로 적어 주세요")
        String reason) {}
