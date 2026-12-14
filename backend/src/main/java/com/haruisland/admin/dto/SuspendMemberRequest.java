package com.haruisland.admin.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;

/**
 * 관리자 회원 정지 (specs/admin.md "정지"). 사유는 조치 이력에 남는다.
 *
 * <p>일수를 {@code Integer}로 받으면 JSON 파서가 {@code 1.5}를 말없이 {@code 1}로 잘라 고른 기간과 다르게 정지된다. 그래서 소수로 받아 소수점이
 * 있으면 400으로 거절한다 (재화 지급과 같은 방식).
 *
 * @param days 정지 일수 (1~365). null이면 기한 없는 정지
 * @param reason 정지 사유 (한 줄, 1~200자)
 */
public record SuspendMemberRequest(
        @Digits(integer = 3, fraction = 0, message = "정지 기간은 정수 일수로 골라 주세요")
        @Min(value = 1, message = "정지 기간은 1일 이상이어야 합니다")
        @Max(
                value = SuspendMemberRequest.MAX_DAYS,
                message = "정지 기간은 " + SuspendMemberRequest.MAX_DAYS + "일 이하로 골라 주세요")
        BigDecimal days,

        @PlainText(
                max = SuspendMemberRequest.REASON_MAX_LENGTH,
                singleLine = true,
                message = "정지 사유는 한 줄로 1~" + SuspendMemberRequest.REASON_MAX_LENGTH + "자까지 입력해 주세요")
        String reason) {

    public static final int MAX_DAYS = 365;
    public static final int REASON_MAX_LENGTH = 200;

    /** 검사를 통과한 일수 (1~365). 기한 없는 정지면 null. */
    public Integer daysValue() {
        return days == null ? null : days.intValueExact();
    }
}
