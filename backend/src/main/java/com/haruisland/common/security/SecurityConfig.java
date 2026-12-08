package com.haruisland.common.security;

import com.haruisland.common.config.AppProperties;
import jakarta.servlet.DispatcherType;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * 보안 설정의 틀. "기본은 로그인 필요, 아래 목록만 예외"로 짠다.
 *
 * <p>새 API를 만들면 따로 손대지 않아도 로그인이 필요한 상태가 된다. 로그인한 사용자는 {@link JwtAuthenticationFilter}가 Access Token을
 * 확인해 등록한다.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** 로그인 없이 열리는 경로. 여기에 추가할 때는 왜 열어야 하는지 주석으로 남긴다. */
    private static final String[] PUBLIC_PATHS = {
        // 가입·로그인·재발급·로그아웃. 쿠키와 티켓은 각 API가 직접 확인한다.
        "/api/auth/signup",
        "/api/auth/login",
        "/api/auth/refresh",
        "/api/auth/logout",
        "/api/auth/check-nickname",
        "/api/auth/oauth/signup",
        // 구글 로그인 시작·콜백
        "/oauth2/**",
        "/login/oauth2/**",
        // WebSocket 첫 연결. 브라우저가 Authorization 헤더를 붙일 수 없어서 인증은 STOMP CONNECT에서 한다.
        "/ws/**",
        // 배포 후 상태 확인. CloudFront 경로에 없어서 밖에서는 열리지 않는다.
        "/actuator/health",
    };

    /** API 문서 화면. springdoc이 켜져 있을 때(local 프로필)만 연다. */
    private static final String[] API_DOCS_PATHS = {"/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**"};

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JsonAuthenticationEntryPoint authenticationEntryPoint,
            JsonAccessDeniedHandler accessDeniedHandler,
            AccessTokenVerifier accessTokenVerifier,
            AccessBlockChecker accessBlockChecker,
            ObjectProvider<OAuth2LoginCustomizer> oauth2LoginCustomizers,
            @Value("${springdoc.api-docs.enabled:false}") boolean apiDocsEnabled)
            throws Exception {
        http
                // 쿠키를 받는 API는 Origin 검사로 막는다 (로그인 기능에서 추가). Spring의 CSRF 토큰은 쓰지 않는다.
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                // 서버 세션을 만들지 않는다 (JSESSIONID 없음).
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .addFilterBefore(
                        new JwtAuthenticationFilter(accessTokenVerifier, accessBlockChecker),
                        UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(handling -> handling.authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(authorize -> {
                    // 오류를 /error로 넘길 때(ERROR 디스패치)는 막지 않는다. 막으면 400·500이 모두 401로 바뀌어 원래 오류가 가려진다.
                    // 주소로 /error를 직접 부르는 요청(REQUEST 디스패치)은 여전히 로그인이 필요하다.
                    authorize.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    authorize.requestMatchers(PUBLIC_PATHS).permitAll();
                    if (apiDocsEnabled) {
                        authorize.requestMatchers(API_DOCS_PATHS).permitAll();
                    }
                    authorize.requestMatchers("/api/admin/**").hasRole(Role.ADMIN.name());
                    authorize.anyRequest().authenticated();
                });
        // 구글 로그인 (로그인 기능이 붙임)
        for (OAuth2LoginCustomizer customizer : oauth2LoginCustomizers) {
            customizer.customize(http);
        }
        return http.build();
    }

    /**
     * 허용 Origin 목록.
     *
     * <p>브라우저에서는 프론트와 API가 같은 주소지만, CloudFront가 Host를 바꿔 보내서 Spring에게는 교차 출처로 보인다. 목록이 없으면 POST가
     * 403으로 막힌다.
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties appProperties) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(appProperties.allowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    /**
     * 비밀번호 해시 (BCrypt). 가입할 때 해시하고 로그인할 때 비교한다.
     *
     * <p>BCrypt는 72바이트가 넘는 비밀번호를 해시하지 않고 예외를 던지므로, 가입은 입력값 검사(@Password)에서 미리 막는다.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 아이디·비밀번호 로그인을 Spring에 맡기지 않는다는 표시.
     *
     * <p>이 빈이 없으면 Spring Boot가 임시 사용자(user)와 무작위 비밀번호를 만들어 로그에 찍는다.
     */
    @Bean
    UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("not supported");
        };
    }
}
