package com.haruisland.admin.dto;

import com.haruisland.admin.domain.Inquiry;
import com.haruisland.admin.domain.InquiryStatus;
import jakarta.validation.constraints.NotNull;

/**
 * 문의 처리 상태 바꾸기: 닫기({@code CLOSED}) 또는 닫은 문의 다시 열기.
 *
 * @param closeReason 닫는 사유 (한 줄, 비워 둬도 됨). 관리자만 본다. 닫을 때만 쓰고 다시 열 때는 쓰지 않는다
 */
public record ChangeInquiryStatusRequest(
        @NotNull(message = "처리 상태를 골라 주세요") InquiryStatus status,

        @PlainText(
                max = Inquiry.CLOSE_REASON_MAX_LENGTH,
                singleLine = true,
                nullable = true,
                message = "종료 사유는 한 줄로 1~" + Inquiry.CLOSE_REASON_MAX_LENGTH + "자까지 입력해 주세요")
        String closeReason) {}
