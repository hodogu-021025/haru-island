package com.haruisland.auth.oauth;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

/**
 * 구글 로그인 실패. 시작 호출 한도를 넘었으면 프론트 {@code /login?error=TOO_MANY_REQUESTS}, 그 밖에는 모두 {@code /login?error=OAUTH_FAILED}로
 * 보낸다.
 *
 * <ul>
 *   <li>시작: 등록되지 않은 제공자(키가 없으면 구글도), 인가 요청을 저장하지 못함(Redis 장애)
 *   <li>콜백: 동의 취소, 구글 쪽 오류, 인가 요청 없음·만료(3분), {@code state} 다름
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
class GoogleLoginFailureHandler implements AuthenticationFailureHandler {

    private final RedisAuthorizationRequestRepository authorizationRequestRepository;
    private final FrontRedirect frontRedirect;

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        logFailure(exception);
        // 콜백에서 인가 요청을 꺼냈으면 그때 이미 지웠다. 꺼내기 전에 실패했으면(state 없음 등) 쿠키와 Redis에 남지 않게 여기서 지운다.
        if (!RedisAuthorizationRequestRepository.removedIn(request)) {
            authorizationRequestRepository.removeAuthorizationRequest(request, response);
        }
        frontRedirect.to(
                response, tooManyRequests(exception) ? FrontRedirect.TOO_MANY_REQUESTS : FrontRedirect.OAUTH_FAILED);
    }

    /** 시작 단계에서 인가 요청을 저장하다 호출 한도에 걸렸는지. Spring이 원래 예외를 감싸서 넘긴다. */
    private static boolean tooManyRequests(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof BusinessException business
                    && business.getErrorCode() == CommonErrorCode.TOO_MANY_REQUESTS) {
                return true;
            }
        }
        return false;
    }

    /**
     * 사용자가 일으키는 실패(동의 취소, 만료, 호출 한도)와 키 없음은 INFO로 오류 코드만 남긴다. 설명에는 개인 정보가 들어갈 수 있다. 그 밖의 시작 실패
     * (Redis 장애 등)는 사람이 봐야 해서 ERROR로 남긴다.
     */
    private static void logFailure(AuthenticationException exception) {
        if (tooManyRequests(exception)) {
            log.info("구글 로그인 시작: IP 호출 한도 초과");
        } else if (exception instanceof OAuth2AuthenticationException oauth) {
            log.info("구글 로그인 실패: {}", oauth.getError().getErrorCode());
        } else if (exception.getCause() instanceof IllegalArgumentException) {
            log.info("구글 로그인 실패: 등록되지 않은 제공자 (키가 없거나 주소가 틀림)");
        } else {
            log.error("구글 로그인 시작 실패", exception);
        }
    }
}
