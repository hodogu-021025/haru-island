package com.haruisland.auth.controller;

import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * {@link IpRateLimited}가 붙은 API의 호출을 컨트롤러 메서드(와 입력값 검사)보다 먼저 센다. 한도를 넘으면 429.
 *
 * <p>여기서 던진 예외도 공통 에러 처리기가 같은 형식으로 바꾼다.
 */
@Component
@RequiredArgsConstructor
class IpRateLimitInterceptor implements HandlerInterceptor {

    private final RateLimiter rateLimiter;
    private final RateLimitProperties limits;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method) {
            IpRateLimited limited = method.getMethodAnnotation(IpRateLimited.class);
            if (limited != null) {
                rateLimiter.checkIp(limited.value(), request, limits.publicApi());
            }
        }
        return true;
    }
}
