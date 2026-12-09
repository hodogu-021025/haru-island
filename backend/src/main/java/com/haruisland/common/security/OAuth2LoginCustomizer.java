package com.haruisland.common.security;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;

/**
 * 구글 로그인(Spring Security OAuth2 로그인)을 보안 설정에 붙이는 입구.
 *
 * <p>common은 기능 패키지를 알 수 없어서, 로그인 기능이 이 인터페이스를 구현해 빈으로 두면 {@link SecurityConfig}가 불러 준다.
 */
public interface OAuth2LoginCustomizer {

    void customize(HttpSecurity http) throws Exception;
}
