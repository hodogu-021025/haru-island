package com.haruisland.common.error;

import lombok.Getter;

/**
 * 서비스가 규칙 위반을 알릴 때 던지는 예외.
 *
 * <p>예: {@code throw new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER);}
 *
 * <p>응답으로 바꾸는 일은 {@link GlobalExceptionHandler} 한 곳에서 한다. 컨트롤러에서 try/catch로 에러 응답을 만들지 않는다.
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.message());
        this.errorCode = errorCode;
    }

    /** 기본 문구 대신 상황에 맞는 문구를 보여 줄 때 쓴다. 문구에 개인 정보를 넣지 않는다. */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
