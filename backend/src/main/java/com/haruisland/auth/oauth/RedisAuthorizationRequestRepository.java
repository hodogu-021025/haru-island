package com.haruisland.auth.oauth;

import com.haruisland.auth.controller.OAuthCookies;
import com.haruisland.auth.domain.OAuthMode;
import com.haruisland.auth.repository.OAuthAuthorizationRequestStore;
import com.haruisland.auth.repository.OAuthAuthorizationRequestStore.StoredAuthorizationRequest;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/**
 * 인가 요청을 서버 세션 대신 Redis에 두고, 쿠키({@code oauth2_auth_request})에는 그 ID만 넣는다.
 *
 * <p>구글에서 돌아오면 Spring이 {@link #removeAuthorizationRequest}로 꺼내 {@code state}를 비교한다. 꺼낼 때 Redis에서 지워서 한 번만
 * 쓰이고, 용도({@link OAuthMode})는 요청 속성에 남겨 성공 처리기가 읽는다.
 *
 * <p>저장(시작)은 IP마다 호출 한도를 센다 ({@code publicApi}, specs/rate-limit.md). 인가 요청은 3분 동안 Redis에 남으므로, 막지 않으면 로그인
 * 없이 시작만 계속 불러 Redis를 채울 수 있다. 넘으면 {@code TOO_MANY_REQUESTS}를 던져 실패 처리기로 간다.
 *
 * <p>Redis에 문제가 생기면: 저장(시작)은 예외를 그대로 던져 실패 처리기로 가고, 꺼내기(콜백)는 "인가 요청 없음"으로 답해 같은 실패 처리기로 간다.
 * 콜백에서 예외를 던지면 Spring이 인증 실패로 보지 않아 백엔드 500 화면이 되기 때문이다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class RedisAuthorizationRequestRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    static final String MODE_ATTRIBUTE = RedisAuthorizationRequestRepository.class.getName() + ".mode";

    private static final String REMOVED_ATTRIBUTE = RedisAuthorizationRequestRepository.class.getName() + ".removed";

    private static final String RATE_LIMIT_NAME = "oauth-start";

    private final OAuthAuthorizationRequestStore store;
    private final OAuthCookies oauthCookies;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;

    /** 이 요청에서 꺼낸 인가 요청의 용도. 꺼낸 적이 없으면 비어 있다. */
    static Optional<OAuthMode> modeOf(HttpServletRequest request) {
        return Optional.ofNullable((OAuthMode) request.getAttribute(MODE_ATTRIBUTE));
    }

    /** 이 요청에서 인가 요청을 이미 지웠는지. 실패 처리기가 한 번 더 지우지 않게 본다. */
    static boolean removedIn(HttpServletRequest request) {
        return request.getAttribute(REMOVED_ATTRIBUTE) != null;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        try {
            return store.find(cookieValue(request))
                    .map(StoredAuthorizationRequest::request)
                    .orElse(null);
        } catch (DataAccessException e) {
            log.error("구글 로그인: 인가 요청을 읽지 못함", e);
            return null;
        }
    }

    /** 구글로 보내기 직전에 불린다. 지금은 로그인으로만 시작한다. 호출 한도를 넘으면 저장하지 않고 {@code TOO_MANY_REQUESTS}를 던진다. */
    @Override
    public void saveAuthorizationRequest(
            OAuth2AuthorizationRequest authorizationRequest, HttpServletRequest request, HttpServletResponse response) {
        if (authorizationRequest == null) {
            removeAuthorizationRequest(request, response);
            return;
        }
        rateLimiter.checkIp(RATE_LIMIT_NAME, request, rateLimits.publicApi());
        String id = store.save(authorizationRequest, OAuthMode.LOGIN);
        response.addHeader(HttpHeaders.SET_COOKIE, oauthCookies.authRequest(id).toString());
    }

    /** 콜백에서 Spring이 부르고, 그 전에 실패했으면 실패 처리기가 부른다. 쿠키와 Redis의 인가 요청을 함께 지운다. */
    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(
            HttpServletRequest request, HttpServletResponse response) {
        request.setAttribute(REMOVED_ATTRIBUTE, Boolean.TRUE);
        response.addHeader(
                HttpHeaders.SET_COOKIE, oauthCookies.expiredAuthRequest().toString());
        Optional<StoredAuthorizationRequest> stored;
        try {
            stored = store.take(cookieValue(request));
        } catch (DataAccessException e) {
            log.error("구글 로그인: 인가 요청을 꺼내지 못함", e);
            return null;
        }
        stored.ifPresent(found -> request.setAttribute(MODE_ATTRIBUTE, found.mode()));
        return stored.map(StoredAuthorizationRequest::request).orElse(null);
    }

    private static String cookieValue(HttpServletRequest request) {
        Cookie cookie = WebUtils.getCookie(request, OAuthCookies.AUTH_REQUEST);
        return cookie == null ? null : cookie.getValue();
    }
}
