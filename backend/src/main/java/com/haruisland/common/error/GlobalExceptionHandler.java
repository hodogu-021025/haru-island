package com.haruisland.common.error;

import com.haruisland.common.error.ErrorResponse.FieldErrorDetail;
import com.haruisland.common.security.SecurityErrorCode;
import com.haruisland.common.time.AppTime;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 모든 예외를 같은 에러 응답 형식으로 바꾸는 한 곳.
 *
 * <p>우리 예외뿐 아니라 Spring이 던지는 예외도 여기서 바꾼다. 빠뜨리면 Spring 기본 에러 모양이 나가서 프론트가 code를 읽지 못한다. Spring
 * Security 필터에서 나는 401·403은 여기까지 오지 않으므로 common.security에서 따로 처리한다.
 */
@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

    private final AppTime appTime;

    // 규칙에 따른 거부와 잘못된 요청은 정상 흐름이라 DEBUG로 남긴다 (로그 레벨 규칙: INFO는 상태 변화만).
    @ExceptionHandler(BusinessException.class)
    ResponseEntity<ErrorResponse> handleBusiness(BusinessException e) {
        log.debug("요청 거부: {}", e.getErrorCode().code());
        return respond(e.getErrorCode(), e.getMessage(), null);
    }

    /** 요청 본문(@Valid)의 입력값 오류. 어느 입력칸이 틀렸는지 함께 알려 준다. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> handleInvalidBody(MethodArgumentNotValidException e) {
        List<FieldErrorDetail> fieldErrors = e.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldErrorDetail(error.getField(), error.getDefaultMessage()))
                .toList();
        return respond(CommonErrorCode.INVALID_INPUT, fieldErrors);
    }

    /** 경로 변수·쿼리 파라미터의 입력값 오류. */
    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ErrorResponse> handleInvalidParameter(HandlerMethodValidationException e) {
        List<FieldErrorDetail> fieldErrors = e.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldErrorDetail(
                                result.getMethodParameter().getParameterName(), error.getDefaultMessage())))
                .toList();
        return respond(CommonErrorCode.INVALID_INPUT, fieldErrors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException e) {
        List<FieldErrorDetail> fieldErrors = e.getConstraintViolations().stream()
                .map(violation ->
                        new FieldErrorDetail(violation.getPropertyPath().toString(), violation.getMessage()))
                .toList();
        return respond(CommonErrorCode.INVALID_INPUT, fieldErrors);
    }

    /** JSON 형식 오류, 시간대 없는 시각, 타입이 안 맞는 값, 빠진 파라미터. */
    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        TypeMismatchException.class,
        ServletRequestBindingException.class,
        MissingServletRequestPartException.class
    })
    ResponseEntity<ErrorResponse> handleBadRequest(Exception e) {
        log.debug("잘못된 요청: {}", e.getClass().getSimpleName());
        return respond(CommonErrorCode.INVALID_INPUT, null);
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    ResponseEntity<ErrorResponse> handleNotFound(Exception e) {
        return respond(CommonErrorCode.NOT_FOUND, null);
    }

    /** 405. 이 경로가 받는 메서드를 Allow 헤더로 함께 알려 준다. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ErrorResponse> handleMethodNotAllowed(HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(CommonErrorCode.METHOD_NOT_ALLOWED.status())
                .headers(e.getHeaders())
                .body(ErrorResponse.of(
                        CommonErrorCode.METHOD_NOT_ALLOWED,
                        CommonErrorCode.METHOD_NOT_ALLOWED.message(),
                        appTime.now()));
    }

    /**
     * DB 제약 위반. 더 정확한 코드가 있으면 서비스에서 잡아 {@link BusinessException}으로 바꾼다.
     *
     * <p>예외 메시지에는 저장하려던 값(이메일 등)이 들어 있을 수 있어서 로그에 남기지 않고, 제약 이름만 남긴다.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException e) {
        String constraint = e.getCause() instanceof org.hibernate.exception.ConstraintViolationException cause
                ? cause.getConstraintName()
                : null;
        log.warn("DB 제약 위반: constraint={}", constraint);
        return respond(CommonErrorCode.CONFLICT, null);
    }

    /**
     * 읽은 뒤 고치거나 지우려는 사이에 다른 요청이 그 행을 먼저 지우거나 바꿨다 (예: 삭제 버튼을 두 번 누름, 섬장의 삭제와 작성자의 수정이 겹침).
     * 서버 오류가 아니라 요청이 겹친 것이므로, 프론트가 화면을 새로 고치도록 409로 답한다 (specs/errors.md).
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ErrorResponse> handleStaleRow(OptimisticLockingFailureException e) {
        log.warn("동시에 바뀐 행: {}", e.getClass().getSimpleName());
        return respond(CommonErrorCode.CONFLICT, null);
    }

    /** 컨트롤러·서비스 안에서 난 권한 오류. 필터에서 난 것은 common.security가 처리한다. */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException e) {
        return respond(CommonErrorCode.ACCESS_DENIED, null);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException e) {
        return respond(SecurityErrorCode.ACCESS_TOKEN_INVALID, null);
    }

    /** 위에서 잡지 못한 모든 예외. 예외 메시지와 스택은 응답에 넣지 않고 로그에만 남긴다. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        if (e instanceof org.springframework.web.ErrorResponse springError
                && springError.getStatusCode().is4xxClientError()) {
            log.debug("잘못된 요청: {}", e.getClass().getSimpleName());
            return respond(toErrorCode(springError.getStatusCode()), null);
        }
        log.error("처리하지 못한 예외", e);
        return respond(CommonErrorCode.INTERNAL_ERROR, null);
    }

    private static ErrorCode toErrorCode(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> CommonErrorCode.NOT_FOUND;
            case 405 -> CommonErrorCode.METHOD_NOT_ALLOWED;
            default -> CommonErrorCode.INVALID_INPUT;
        };
    }

    private ResponseEntity<ErrorResponse> respond(ErrorCode errorCode, List<FieldErrorDetail> fieldErrors) {
        return respond(errorCode, errorCode.message(), fieldErrors);
    }

    private ResponseEntity<ErrorResponse> respond(
            ErrorCode errorCode, String message, List<FieldErrorDetail> fieldErrors) {
        return ResponseEntity.status(errorCode.status())
                .body(ErrorResponse.of(errorCode, message, appTime.now(), fieldErrors));
    }
}
