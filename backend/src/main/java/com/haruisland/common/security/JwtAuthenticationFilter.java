package com.haruisland.common.security;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.web.RequestIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * {@code Authorization: Bearer <Access Token>}을 확인해 로그인한 사용자({@link AuthUser})를 등록한다.
 *
 * <p>토큰이 없거나 틀려도 <b>여기서 응답을 끝내지 않고</b> 로그인하지 않은 요청으로 넘긴다. 로그인이 필요한 경로면 뒤에서
 * {@link JsonAuthenticationEntryPoint}가 401·403으로 답하고, 그때 쓸 사유를 요청 속성에 남겨 둔다. 여기서 바로 끊으면 로그인·재발급처럼
 * 로그인 없이 부르는 API까지, 만료된 토큰이 헤더에 붙어 있다는 이유로 막힌다 (재발급 요청이 401 "만료"를 받으면 프론트가 재발급을 반복한다).
 *
 * <p>Spring 빈으로 등록하지 않고 {@link SecurityConfig}에서 직접 만든다. 빈으로 두면 Spring Boot가 보안 필터 밖에도 한 번 더 등록한다.
 */
@RequiredArgsConstructor
class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** 토큰이 거부된 사유({@link BusinessException})를 담는 요청 속성. */
    static final String FAILURE_ATTRIBUTE = JwtAuthenticationFilter.class.getName() + ".FAILURE";

    private static final String BEARER_PREFIX = "Bearer ";

    private final AccessTokenVerifier accessTokenVerifier;
    private final AccessBlockChecker accessBlockChecker;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String token = bearerToken(request);
        if (token != null) {
            try {
                AccessToken accessToken = accessTokenVerifier.verify(token);
                // 서명을 확인한 순간부터 이 요청의 모든 로그 줄에 회원 번호를 찍는다 (아래에서 막히는 요청 포함). 요청이 끝나면
                // RequestIdFilter가 지운다.
                MDC.put(RequestIdFilter.MDC_USER_ID, String.valueOf(accessToken.userId()));
                accessBlockChecker.check(accessToken);
                authenticate(accessToken);
            } catch (BusinessException e) {
                // 틀린 토큰을 보낸 요청은 다른 방법으로 인증돼 있더라도 로그인하지 않은 것으로 본다.
                SecurityContextHolder.clearContext();
                request.setAttribute(FAILURE_ATTRIBUTE, e);
            }
        }
        filterChain.doFilter(request, response);
    }

    private static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return null;
        }
        String token = header.substring(BEARER_PREFIX.length()).strip();
        return token.isEmpty() ? null : token;
    }

    private static void authenticate(AccessToken accessToken) {
        AuthUser authUser = new AuthUser(accessToken.userId(), accessToken.role());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                authUser,
                null,
                List.of(new SimpleGrantedAuthority(accessToken.role().authority()))));
        SecurityContextHolder.setContext(context);
    }
}
