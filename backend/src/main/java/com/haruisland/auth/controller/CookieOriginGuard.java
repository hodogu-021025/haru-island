package com.haruisland.auth.controller;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.common.config.AppProperties;
import com.haruisland.common.error.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/**
 * 쿠키로 인증하는 API(재발급, 로그아웃, 구글 가입)와 되돌릴 수 없는 회원 탈퇴의 {@code Origin}을 확인한다 (CSRF 막기, specs/auth.md
 * "재발급").
 *
 * <p>쿠키는 {@code SameSite=Lax}라 다른 사이트의 POST에는 실리지 않지만, 그것만 믿지 않는다. 나중에 프론트와 API 도메인을 나눠
 * {@code SameSite=None}으로 바꿔도 막히도록 한 겹 더 둔다. 허용 목록은 CORS와 같다 ({@code app.allowed-origins}).
 *
 * <p>헤더가 없어도 거부한다. 브라우저는 POST에 항상 {@code Origin}을 싣기 때문에 정상 프론트에는 영향이 없다. 허용 목록 밖의 Origin은 지금은
 * 앞단의 CORS 필터가 먼저 403으로 막지만, CORS 설정이 바뀌어도 이 API는 막히도록 같은 목록으로 한 번 더 본다.
 */
@Component
class CookieOriginGuard {

    private final Set<String> allowedOrigins;

    CookieOriginGuard(AppProperties appProperties) {
        this.allowedOrigins = Set.copyOf(appProperties.allowedOrigins());
    }

    /** @throws BusinessException 허용 목록에 없거나 없는 Origin이면 {@code 403 INVALID_ORIGIN} */
    void check(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null || !allowedOrigins.contains(origin)) {
            throw new BusinessException(AuthErrorCode.INVALID_ORIGIN);
        }
    }
}
