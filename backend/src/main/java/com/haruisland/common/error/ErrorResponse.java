package com.haruisland.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * 모든 기능이 같이 쓰는 에러 응답 형식.
 *
 * @param code 에러 코드. 프론트는 이 값으로만 분기한다
 * @param message 사용자에게 보여 줄 수 있는 문구
 * @param timestamp 에러 발생 시각 (UTC)
 * @param fieldErrors 입력값 오류일 때만 포함하는 입력칸별 오류
 */
public record ErrorResponse(
        String code,
        String message,
        Instant timestamp,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<FieldErrorDetail> fieldErrors) {

    public record FieldErrorDetail(String field, String message) {}

    public static ErrorResponse of(ErrorCode errorCode, String message, Instant timestamp) {
        return new ErrorResponse(errorCode.code(), message, timestamp, null);
    }

    public static ErrorResponse of(
            ErrorCode errorCode, String message, Instant timestamp, List<FieldErrorDetail> fieldErrors) {
        return new ErrorResponse(errorCode.code(), message, timestamp, fieldErrors);
    }
}
