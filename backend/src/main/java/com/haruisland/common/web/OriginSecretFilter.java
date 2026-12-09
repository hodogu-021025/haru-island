package com.haruisland.common.web;

import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.error.ErrorResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * CloudFront가 원본 요청에 붙이는 비밀 헤더({@value #HEADER})를 검사한다 (specs/rate-limit.md "사용자 IP 판별").
 *
 * <ul>
 *   <li>맞으면 요청 속성 {@link ClientIpResolver#TRUSTED_PROXY_ATTRIBUTE}를 {@code true}로 넣는다. 이때만 {@link
 *       ClientIpResolver}가 {@code CloudFront-Viewer-Address}의 IP를 사용자 IP로 쓴다.
 *   <li>없거나 틀리면 {@code 403 ACCESS_DENIED}. EC2 보안 그룹을 CloudFront 전용으로 막아도 다른 사람이 만든 CloudFront로는 들어올 수
 *       있어서, 그런 요청이 {@code CloudFront-Viewer-Address}를 꾸며 남의 IP로 세게 하지 못하게 막는다.
 *   <li>비밀값이 설정되지 않은 환경(로컬, 테스트)에서는 검사하지 않고 속성도 넣지 않는다. 사용자 IP는 {@code getRemoteAddr()}다.
 * </ul>
 *
 * <p>Spring Security보다 먼저, 요청 ID 필터 바로 다음에 돈다. 그래서 거부 로그에도 요청 ID가 찍히고, 거부된 요청은 인증·CORS까지 가지 않는다.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class OriginSecretFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Origin-Secret";

    private final ErrorResponseWriter errorResponseWriter;

    /** 비밀값의 SHA-256. 검사하지 않는 환경이면 null */
    private final byte[] expectedDigest;

    public OriginSecretFilter(OriginSecretProperties properties, ErrorResponseWriter errorResponseWriter) {
        this.errorResponseWriter = errorResponseWriter;
        this.expectedDigest = properties.enabled() ? sha256(properties.value()) : null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (expectedDigest == null) {
            filterChain.doFilter(request, response);
            return;
        }
        String received = request.getHeader(HEADER);
        if (received == null || !matches(received)) {
            // 헤더 값은 찍지 않는다. 비밀값과 거의 같은 값이 로그에 남을 수 있다.
            log.warn(
                    "원본 비밀 헤더 불일치로 거부: {} {}, 헤더 {}, remote={}",
                    request.getMethod(),
                    request.getRequestURI(),
                    received == null ? "없음" : "틀림",
                    request.getRemoteAddr());
            errorResponseWriter.write(response, CommonErrorCode.ACCESS_DENIED);
            return;
        }
        request.setAttribute(ClientIpResolver.TRUSTED_PROXY_ATTRIBUTE, Boolean.TRUE);
        filterChain.doFilter(request, response);
    }

    /**
     * 상수 시간 비교. {@link MessageDigest#isEqual}은 길이가 다르면 바로 끝나므로, 두 값을 같은 길이의 해시로 바꾼 뒤 비교해 길이도 드러나지
     * 않게 한다.
     */
    private boolean matches(String received) {
        return MessageDigest.isEqual(sha256(received), expectedDigest);
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256은 모든 JVM에 있다", e);
        }
    }
}
