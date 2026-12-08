package com.haruisland.auth.oauth;

import com.haruisland.common.config.AppProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

/** 구글 OAuth 클라이언트 등록. 키({@code app.google.*})가 없으면 등록된 클라이언트가 없다. */
@Configuration
class GoogleOAuthConfig {

    private static final String GOOGLE = "google";

    /** 구글에 등록한 리디렉션 URI와 글자까지 같아야 한다. */
    private static final String CALLBACK_PATH = "/login/oauth2/code/google";

    /**
     * 구글 클라이언트. 리디렉션 URI는 프론트 주소로 고정한다: Spring 기본값({@code {baseUrl}})은 요청의 Host로 만드는데, Vite proxy나
     * CloudFront를 거치면 Host가 백엔드 주소로 바뀌어 구글에 등록한 URI와 달라진다.
     */
    @Bean
    ClientRegistrationRepository clientRegistrationRepository(
            GoogleOAuthProperties properties, AppProperties appProperties) {
        if (!properties.configured()) {
            return registrationId -> null;
        }
        ClientRegistration google = CommonOAuth2Provider.GOOGLE
                .getBuilder(GOOGLE)
                .clientId(properties.clientId())
                .clientSecret(properties.clientSecret())
                .redirectUri(appProperties.frontBaseUrl() + CALLBACK_PATH)
                .scope("openid", "profile", "email")
                .build();
        return registrationId -> GOOGLE.equals(registrationId) ? google : null;
    }
}
