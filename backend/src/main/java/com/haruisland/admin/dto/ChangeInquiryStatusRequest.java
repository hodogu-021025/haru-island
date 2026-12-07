package com.haruisland.admin.dto;

import com.haruisland.admin.domain.InquiryStatus;
import jakarta.validation.constraints.NotNull;

/** 문의 처리 상태 바꾸기: 닫기({@code CLOSED}) 또는 닫은 문의 다시 열기. */
public record ChangeInquiryStatusRequest(
        @NotNull(message = "처리 상태를 골라 주세요") InquiryStatus status) {}
