package com.haruisland.common.error;

import com.haruisland.common.time.AppTime;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 컨트롤러 밖(서블릿 필터, Spring Security)에서 에러 응답을 직접 쓸 때 쓴다.
 *
 * <p>필터에서 난 오류는 {@link GlobalExceptionHandler}가 잡지 못하므로, 같은 형식을 여기서 만든다.
 */
@Component
@RequiredArgsConstructor
public class ErrorResponseWriter {

    private final ObjectMapper objectMapper;
    private final AppTime appTime;

    public void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        write(response, errorCode, errorCode.message());
    }

    /** 기본 문구 대신 상황에 맞는 문구로 응답한다 (예: 정지 기한). */
    public void write(HttpServletResponse response, ErrorCode errorCode, String message) throws IOException {
        response.setStatus(errorCode.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(), ErrorResponse.of(errorCode, message, appTime.now()));
    }
}
