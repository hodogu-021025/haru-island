package com.haruisland.ai.service;

import com.haruisland.ai.domain.AiCallResult;
import com.haruisland.ai.domain.AiFailure;
import lombok.Getter;

/**
 * LLM 호출이 실패한 이유. 서비스가 호출 기록의 결과와 응답 코드(422·503)로 바꾼다.
 *
 * <p>메시지에 사용자가 말한 내용이나 LLM 응답 원문을 넣지 않는다.
 */
@Getter
public class AiCallException extends RuntimeException {

    private final AiCallResult result;
    private final transient AiFailure failure;

    public AiCallException(AiCallResult result, AiFailure failure) {
        super(result + ": " + failure.type());
        this.result = result;
        this.failure = failure;
    }

    public AiCallException(AiCallResult result, AiFailure failure, Throwable cause) {
        super(result + ": " + failure.type(), cause);
        this.result = result;
        this.failure = failure;
    }

    public static AiCallException parseFailed(String reason) {
        return new AiCallException(AiCallResult.PARSE_FAILED, AiFailure.of("PARSE_FAILED", reason));
    }
}
