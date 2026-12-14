package com.haruisland.auth.oauth;

import com.haruisland.auth.controller.OAuthCookies;
import com.haruisland.auth.controller.RefreshCookie;
import com.haruisland.auth.domain.GoogleIdentity;
import com.haruisland.auth.domain.OAuthMode;
import com.haruisland.auth.service.GoogleLoginService;
import com.haruisland.auth.service.GoogleLoginService.GoogleLoginResult;
import com.haruisland.common.security.AccountSuspendedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/**
 * 구글 로그인이 끝나고 돌아왔을 때. 로그인시키거나(Refresh 쿠키) 가입 티켓을 만들고(티켓 쿠키) 프론트로 보낸다.
 *
 * <ul>
 *   <li>연결된 회원: {@code /oauth/callback}. 프론트가 재발급 API로 Access Token을 받는다
 *   <li>처음 온 구글 계정: {@code /oauth/nickname}
 *   <li>정지된 회원: {@code /login?error=ACCOUNT_SUSPENDED}
 *   <li>그 밖의 실패(Redis 장애 등): {@code /login?error=OAUTH_FAILED}
 * </ul>
 *
 * <p>토큰을 주소에 붙이지 않는다. 주소는 브라우저 기록·서버 로그·Referer에 남는다. 세션에도 로그인 정보를 저장하지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class GoogleLoginSuccessHandler implements AuthenticationSuccessHandler {

    private final GoogleLoginService googleLoginService;
    private final RefreshCookie refreshCookie;
    private final OAuthCookies oauthCookies;
    private final FrontRedirect frontRedirect;

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        frontRedirect.to(response, targetPath(request, response, authentication));
    }

    /** 로그인시키거나 가입 티켓을 만들고, 그 결과에 맞는 쿠키를 싣는다. @return 보낼 프론트 경로 */
    private String targetPath(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        if (RedisAuthorizationRequestRepository.modeOf(request).orElse(null) != OAuthMode.LOGIN) {
            log.warn("구글 로그인 실패: 인가 요청의 용도가 로그인이 아님");
            return FrontRedirect.OAUTH_FAILED;
        }
        try {
            GoogleLoginResult result = googleLoginService.loginOrStartSignup(identityOf(authentication));
            return switch (result) {
                case GoogleLoginResult.LoggedIn loggedIn -> {
                    response.addHeader(
                            HttpHeaders.SET_COOKIE,
                            refreshCookie.of(loggedIn.login().refreshToken()).toString());
                    // 예전에 가입하다 만 티켓이 남아 있으면 지운다.
                    response.addHeader(
                            HttpHeaders.SET_COOKIE, oauthCookies.expiredSignup().toString());
                    yield FrontRedirect.CALLBACK;
                }
                case GoogleLoginResult.SignupRequired signup -> {
                    response.addHeader(
                            HttpHeaders.SET_COOKIE,
                            oauthCookies.signup(signup.ticketId()).toString());
                    // 이 브라우저에 다른 회원의 로그인이 남아 있으면 닉네임 화면이 그 회원으로 로그인된 것으로 보고 넘어가 버린다.
                    // 다른 계정으로 로그인하려는 것이므로 연결된 회원으로 로그인할 때처럼 이전 로그인을 이 브라우저에서 지운다.
                    response.addHeader(
                            HttpHeaders.SET_COOKIE, refreshCookie.expired().toString());
                    yield FrontRedirect.NICKNAME;
                }
            };
        } catch (AccountSuspendedException e) {
            return FrontRedirect.ACCOUNT_SUSPENDED;
        } catch (RuntimeException e) {
            // Redis 장애나 코드 오류: 사람이 봐야 한다.
            log.error("구글 로그인 처리 실패", e);
            return FrontRedirect.OAUTH_FAILED;
        }
    }

    /** openid 범위를 쓰므로 사용자는 OIDC 사용자이고, {@code sub}와 {@code email}은 ID 토큰의 값이다. */
    private static GoogleIdentity identityOf(Authentication authentication) {
        OAuth2User user = (OAuth2User) authentication.getPrincipal();
        return new GoogleIdentity(user.getAttribute("sub"), user.getAttribute("email"));
    }
}
