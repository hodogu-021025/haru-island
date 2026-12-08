package com.haruisland.auth.oauth;

import com.haruisland.common.config.AppProperties;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;

/**
 * 구글 로그인 뒤 프론트로 보내는 리다이렉트.
 *
 * <p>상대 경로로 보내면 Tomcat이 요청의 Host로 절대 주소를 만든다. CloudFront나 Vite proxy를 거치면 그 Host가 백엔드 주소라 프론트가
 * 아닌 곳으로 간다. 그래서 설정의 프론트 주소({@code app.front-base-url})를 앞에 붙인다.
 */
@Component
class FrontRedirect {

    /** 연결된 회원으로 로그인함. 프론트가 재발급 API로 Access Token을 받는다. */
    static final String CALLBACK = "/oauth/callback";

    /** 처음 온 구글 계정. 닉네임을 받아 가입한다. */
    static final String NICKNAME = "/oauth/nickname";

    /** 쿼리에는 에러 코드만 넣고 개인 정보는 넣지 않는다 (specs/errors.md). */
    static final String OAUTH_FAILED = "/login?error=OAUTH_FAILED";

    static final String ACCOUNT_SUSPENDED = "/login?error=ACCOUNT_SUSPENDED";

    /** 구글 로그인 시작을 IP 호출 한도보다 많이 부름. */
    static final String TOO_MANY_REQUESTS = "/login?error=TOO_MANY_REQUESTS";

    private final String frontBaseUrl;

    FrontRedirect(AppProperties appProperties) {
        this.frontBaseUrl = appProperties.frontBaseUrl();
    }

    /** @param path {@code /}로 시작하는 프론트 경로 */
    void to(HttpServletResponse response, String path) throws IOException {
        response.sendRedirect(frontBaseUrl + path);
    }
}
