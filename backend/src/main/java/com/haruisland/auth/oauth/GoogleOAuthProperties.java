package com.haruisland.auth.oauth;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 구글 OAuth 클라이언트 설정 ({@code app.google.*}). 비밀값이라 환경변수로만 받는다.
 *
 * <p>키가 없는 팀원도 서버는 뜨게 한다. 키가 없으면 구글 로그인을 누를 때 프론트 {@code /login?error=OAUTH_FAILED}로 돌아간다.
 *
 * @param clientId Google Cloud Console의 OAuth 클라이언트 ID
 * @param clientSecret 그 클라이언트의 보안 비밀
 */
@ConfigurationProperties(prefix = "app.google")
public record GoogleOAuthProperties(String clientId, String clientSecret) {

    public boolean configured() {
        return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
    }
}
