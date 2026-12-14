package com.haruisland.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청마다 ID를 붙여 모든 로그 줄에 찍고, 응답 헤더로도 돌려준다.
 *
 * <p>사용자가 겪은 오류를 응답의 X-Request-Id로 로그에서 바로 찾을 수 있다. CloudFront를 거친 요청은 CloudFront가 붙인 ID를 그대로 써서
 * CloudFront 로그와도 이어진다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String RESPONSE_HEADER = "X-Request-Id";
    public static final String MDC_REQUEST_ID = "requestId";
    public static final String MDC_USER_ID = "userId";

    private static final String CLOUDFRONT_HEADER = "X-Amz-Cf-Id";

    /** 헤더 값을 그대로 로그에 찍으므로, 정해진 문자와 길이만 받는다. */
    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9_=-]{1,128}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String requestId = resolveRequestId(request);
        MDC.put(MDC_REQUEST_ID, requestId);
        response.setHeader(RESPONSE_HEADER, requestId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            // 스레드를 다시 쓰므로 비우지 않으면 다음 요청 로그에 남의 값이 찍힌다.
            MDC.remove(MDC_REQUEST_ID);
            MDC.remove(MDC_USER_ID);
        }
    }

    private static String resolveRequestId(HttpServletRequest request) {
        String fromCloudFront = request.getHeader(CLOUDFRONT_HEADER);
        if (fromCloudFront != null && SAFE_ID.matcher(fromCloudFront).matches()) {
            return fromCloudFront;
        }
        return UUID.randomUUID().toString();
    }
}
