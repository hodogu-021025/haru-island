package com.haruisland.auth.controller;

import com.haruisland.auth.domain.OAuthTimeouts;
import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * 구글 로그인 동안 잠깐 쓰는 쿠키. 쿠키에는 추측할 수 없는 ID만 넣고, 내용은 Redis에 둔다.
 *
 * <p>모두 {@code HttpOnly}, {@code Secure}, {@code SameSite=Lax}다. 구글에서 돌아오는 요청은 다른 사이트에서 시작된 페이지 이동이라
 * {@code Strict}면 쿠키가 실리지 않는다. 수명은 Redis에 둔 내용의 TTL과 같다.
 *
 * <ul>
 *   <li>{@code oauth2_auth_request}: 인가 요청 ID. 구글로 보낼 때 만들고 돌아오면 지운다 ({@code Path=/}, 3분)
 *   <li>{@code oauth_signup}: 가입 티켓 ID. 구글 첫 로그인부터 닉네임 입력까지 ({@code Path=/api/auth/oauth}, 10분)
 * </ul>
 */
@Component
public class OAuthCookies {

    public static final String AUTH_REQUEST = "oauth2_auth_request";
    public static final String SIGNUP = "oauth_signup";

    /** 구글 콜백(/login/oauth2/code/google)에도 실려야 해서 경로를 좁히지 않는다. */
    private static final String AUTH_REQUEST_PATH = "/";

    /** 구글 가입 API에만 실린다. */
    private static final String SIGNUP_PATH = "/api/auth/oauth";

    public ResponseCookie authRequest(String id) {
        return cookie(AUTH_REQUEST, id, AUTH_REQUEST_PATH, OAuthTimeouts.AUTH_REQUEST);
    }

    public ResponseCookie expiredAuthRequest() {
        return cookie(AUTH_REQUEST, "", AUTH_REQUEST_PATH, Duration.ZERO);
    }

    public ResponseCookie signup(String ticketId) {
        return cookie(SIGNUP, ticketId, SIGNUP_PATH, OAuthTimeouts.SIGNUP_TICKET);
    }

    public ResponseCookie expiredSignup() {
        return cookie(SIGNUP, "", SIGNUP_PATH, Duration.ZERO);
    }

    private static ResponseCookie cookie(String name, String value, String path, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path(path)
                .maxAge(maxAge)
                .build();
    }
}
