package com.haruisland.common.websocket;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.error.ErrorCode;
import com.haruisland.common.error.ErrorResponse;
import com.haruisland.common.error.ErrorResponse.FieldErrorDetail;
import com.haruisland.common.time.AppTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.support.MethodArgumentNotValidException;
import org.springframework.messaging.handler.annotation.support.MethodArgumentTypeMismatchException;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ControllerAdvice;

/**
 * STOMP 메시지 핸들러({@code @MessageMapping})에서 난 예외를 보낸 사람의 {@code /user/queue/errors}로 알린다. 연결은 끊지 않는다
 * (CONVENTIONS의 에러 처리, specs/errors.md의 STOMP에서 에러를 보내는 방법).
 *
 * <p>REST의 {@code GlobalExceptionHandler}와 같은 에러 응답 형식을 쓴다. 같은 사람이 여러 연결을 갖지 않지만, 보낸 그 연결에만 가도록
 * {@code broadcast = false}로 둔다.
 */
@Slf4j
@ControllerAdvice
@RequiredArgsConstructor
public class StompMessageExceptionHandler {

    static final String ERROR_QUEUE = "/queue/errors";

    private final AppTime appTime;

    @MessageExceptionHandler(BusinessException.class)
    @SendToUser(destinations = ERROR_QUEUE, broadcast = false)
    public ErrorResponse handleBusiness(BusinessException e) {
        log.debug("STOMP 요청 거부: {}", e.getErrorCode().code());
        return ErrorResponse.of(e.getErrorCode(), e.getMessage(), appTime.now());
    }

    /** 본문 검사(@Valid) 실패. 어느 값이 틀렸는지 함께 알려 준다. */
    @MessageExceptionHandler(MethodArgumentNotValidException.class)
    @SendToUser(destinations = ERROR_QUEUE, broadcast = false)
    public ErrorResponse handleInvalidPayload(MethodArgumentNotValidException e) {
        BindingResult result = e.getBindingResult();
        List<FieldErrorDetail> fieldErrors = result == null
                ? null
                : result.getAllErrors().stream()
                        .map(error -> new FieldErrorDetail(
                                error instanceof FieldError field ? field.getField() : error.getObjectName(),
                                error.getDefaultMessage()))
                        .toList();
        return invalidInput(fieldErrors);
    }

    /** JSON 형식 오류, 주소의 번호가 숫자가 아님. */
    @MessageExceptionHandler({MessageConversionException.class, MethodArgumentTypeMismatchException.class})
    @SendToUser(destinations = ERROR_QUEUE, broadcast = false)
    public ErrorResponse handleUnreadable(Exception e) {
        return invalidInput(null);
    }

    /** 예상하지 못한 예외. 내용은 로그에만 남긴다. */
    @MessageExceptionHandler(Exception.class)
    @SendToUser(destinations = ERROR_QUEUE, broadcast = false)
    public ErrorResponse handleUnexpected(Exception e) {
        log.error("STOMP 메시지 처리 실패", e);
        return respond(CommonErrorCode.INTERNAL_ERROR);
    }

    private ErrorResponse invalidInput(List<FieldErrorDetail> fieldErrors) {
        ErrorCode code = CommonErrorCode.INVALID_INPUT;
        return ErrorResponse.of(code, code.message(), appTime.now(), fieldErrors);
    }

    private ErrorResponse respond(ErrorCode code) {
        return ErrorResponse.of(code, code.message(), appTime.now());
    }
}
