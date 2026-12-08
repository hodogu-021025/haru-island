package com.haruisland.auth.oauth;

import com.haruisland.common.security.OAuth2LoginCustomizer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.stereotype.Component;

/**
 * 구글 로그인을 Spring Security에 붙인다 (specs/auth.md "구글 로그인"). 경로는 Spring 기본값이다: 시작 {@code
 * /oauth2/authorization/google}, 콜백 {@code /login/oauth2/code/google}.
 *
 * <ul>
 *   <li>인가 요청은 Redis에 둔다 ({@link RedisAuthorizationRequestRepository}). 서버 세션을 만들지 않는다
 *   <li>로그인 정보는 이 요청 안에서만 쓰고 저장하지 않는다. 구글의 Access Token도 다시 쓰지 않으므로 보관하지 않는다
 *   <li>시작·콜백의 실패는 모두 {@link GoogleLoginFailureHandler}가 프론트 {@code /login?error=OAUTH_FAILED}로 보낸다. 키가 없으면
 *       등록된 구글 클라이언트가 없어서 시작에서 실패한다
 * </ul>
 */
@Component
@RequiredArgsConstructor
class GoogleLoginSecurity implements OAuth2LoginCustomizer {

    private final ClientRegistrationRepository clients;
    private final RedisAuthorizationRequestRepository authorizationRequestRepository;
    private final GoogleLoginSuccessHandler successHandler;
    private final GoogleLoginFailureHandler failureHandler;

    @Override
    public void customize(HttpSecurity http) throws Exception {
        http.oauth2Login(oauth2 -> oauth2.clientRegistrationRepository(clients)
                // Spring이 만드는 기본 로그인 화면(/login)을 쓰지 않는다. 로그인 화면은 프론트에 있다.
                .loginPage("/login")
                .authorizationEndpoint(
                        endpoint -> endpoint.authorizationRequestRepository(authorizationRequestRepository))
                // 시작 단계의 실패(등록되지 않은 제공자, 키 없음, 인가 요청을 저장하지 못함)도 콜백 실패와 같은 처리기로 보낸다.
                // 기본값은 백엔드의 500 오류 화면이다.
                .withObjectPostProcessor(new ObjectPostProcessor<OAuth2AuthorizationRequestRedirectFilter>() {
                    @Override
                    public <O extends OAuth2AuthorizationRequestRedirectFilter> O postProcess(O filter) {
                        filter.setAuthenticationFailureHandler(failureHandler);
                        return filter;
                    }
                })
                .securityContextRepository(new RequestAttributeSecurityContextRepository())
                .authorizedClientRepository(NOT_STORED)
                .successHandler(successHandler)
                .failureHandler(failureHandler));
    }

    /** 구글 API를 다시 부르지 않으므로 구글의 Access Token을 보관하지 않는다 (기본값은 서버 메모리에 쌓는다). */
    private static final OAuth2AuthorizedClientRepository NOT_STORED = new OAuth2AuthorizedClientRepository() {
        @Override
        public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(
                String clientRegistrationId, Authentication principal, HttpServletRequest request) {
            return null;
        }

        @Override
        public void saveAuthorizedClient(
                OAuth2AuthorizedClient authorizedClient,
                Authentication principal,
                HttpServletRequest request,
                HttpServletResponse response) {}

        @Override
        public void removeAuthorizedClient(
                String clientRegistrationId,
                Authentication principal,
                HttpServletRequest request,
                HttpServletResponse response) {}
    };
}
