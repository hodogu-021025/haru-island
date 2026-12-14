package com.haruisland.common.security;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.ErrorResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * 로그인하지 않은 요청에 리다이렉트 없이 JSON으로 응답한다.
 *
 * <p>토큰이 없으면 {@code 401 ACCESS_TOKEN_INVALID}. 토큰이 있었는데 거부됐으면 {@link JwtAuthenticationFilter}가 남긴 사유로 답한다
 * (만료 {@code 401 ACCESS_TOKEN_EXPIRED}, 정지 {@code 403 ACCOUNT_SUSPENDED}).
 */
@Component
@RequiredArgsConstructor
public class JsonAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ErrorResponseWriter errorResponseWriter;

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        if (request.getAttribute(JwtAuthenticationFilter.FAILURE_ATTRIBUTE) instanceof BusinessException failure) {
            errorResponseWriter.write(response, failure.getErrorCode(), failure.getMessage());
            return;
        }
        errorResponseWriter.write(response, SecurityErrorCode.ACCESS_TOKEN_INVALID);
    }
}
