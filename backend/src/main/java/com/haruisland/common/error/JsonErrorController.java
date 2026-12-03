package com.haruisland.common.error;

import com.haruisland.common.security.SecurityErrorCode;
import com.haruisland.common.time.AppTime;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 컨트롤러 밖에서 난 오류도 같은 에러 형식으로 응답한다.
 *
 * <p>서블릿 필터의 예외나 {@code response.sendError()}(예: 보안 필터가 주소에 ';'가 든 요청을 거부할 때)는 {@link
 * GlobalExceptionHandler}를 거치지 않고 /error로 넘어온다. 이 클래스가 없으면 Spring Boot 기본 에러 모양이 나가서 프론트가 code를 읽지
 * 못한다.
 */
@RestController
@RequiredArgsConstructor
public class JsonErrorController implements ErrorController {

    private final AppTime appTime;

    @RequestMapping("${server.error.path:/error}")
    ResponseEntity<ErrorResponse> error(HttpServletRequest request) {
        ErrorCode errorCode = toErrorCode(request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE));
        return ResponseEntity.status(errorCode.status())
                .body(ErrorResponse.of(errorCode, errorCode.message(), appTime.now()));
    }

    private static ErrorCode toErrorCode(Object statusAttribute) {
        int status = statusAttribute instanceof Integer value ? value : 500;
        return switch (status) {
            case 401 -> SecurityErrorCode.ACCESS_TOKEN_INVALID;
            case 403 -> CommonErrorCode.ACCESS_DENIED;
            case 404 -> CommonErrorCode.NOT_FOUND;
            case 405 -> CommonErrorCode.METHOD_NOT_ALLOWED;
            case 409 -> CommonErrorCode.CONFLICT;
            case 429 -> CommonErrorCode.TOO_MANY_REQUESTS;
            default -> status >= 400 && status < 500 ? CommonErrorCode.INVALID_INPUT : CommonErrorCode.INTERNAL_ERROR;
        };
    }
}
