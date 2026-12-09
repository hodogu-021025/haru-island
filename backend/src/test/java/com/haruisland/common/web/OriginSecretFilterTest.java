package com.haruisland.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.common.error.ErrorResponseWriter;
import com.haruisland.common.ratelimit.RateLimit;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.support.IntegrationTest;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * 원본 비밀 헤더 검사부터 호출 제한까지 이어서 확인한다: 맞는 헤더면 사용자 IP({@code CloudFront-Viewer-Address})로 세고, 없거나 틀리면
 * 403으로 막는다. 비밀값이 없는 환경(test 프로필의 실제 빈)에서는 헤더를 믿지 않고 원격 주소로 센다.
 *
 * <p>모든 통합 테스트가 같은 앱을 나눠 쓰도록 비밀값을 설정 파일에 넣지 않고, 비밀값이 있는 필터는 테스트에서 직접 만든다. 세는 것은 실제
 * {@link RateLimiter}와 Redis다.
 */
@IntegrationTest
class OriginSecretFilterTest {

    private static final String SECRET = "dGVzdC1vbmx5LW9yaWdpbi1zZWNyZXQtMDEyMzQ1Njc4OWFiY2RlZg==";
    private static final String CLOUDFRONT_IP = "130.176.0.1";
    private static final String VIEWER_IP = "203.0.113.7";
    private static final RateLimit LIMIT = new RateLimit(100, Duration.ofMinutes(1));

    @Autowired
    RateLimiter rateLimiter;

    @Autowired
    ErrorResponseWriter errorResponseWriter;

    @Autowired
    OriginSecretFilter appFilter;

    @Autowired
    StringRedisTemplate redisTemplate;

    private final String name = "origin-test-" + UUID.randomUUID();
    private final AtomicInteger counted = new AtomicInteger();

    @AfterEach
    void cleanUp() {
        redisTemplate.delete(redisTemplate.keys("rate:" + name + ":*"));
    }

    @Test
    @DisplayName("맞는 원본 비밀 헤더면 CloudFront-Viewer-Address의 사용자 IP로 센다")
    void countsByViewerIpWhenSecretMatches() throws Exception {
        MockHttpServletRequest request = cloudFrontRequest();
        request.addHeader(OriginSecretFilter.HEADER, SECRET);

        MockHttpServletResponse response = run(enabledFilter(), request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(counted).hasValue(1);
        assertThat(redisTemplate.hasKey(key(VIEWER_IP))).isTrue();
        assertThat(redisTemplate.hasKey(key(CLOUDFRONT_IP))).isFalse();
    }

    @Test
    @DisplayName("원본 비밀 헤더가 틀리면 403으로 막고 세지 않는다")
    void rejectsWrongSecret() throws Exception {
        MockHttpServletRequest request = cloudFrontRequest();
        request.addHeader(OriginSecretFilter.HEADER, SECRET.substring(0, SECRET.length() - 1) + "x");

        assertRejected(run(enabledFilter(), request));
    }

    @Test
    @DisplayName("원본 비밀 헤더가 없으면 403으로 막고 세지 않는다 (다른 사람이 만든 CloudFront, 직접 접속)")
    void rejectsMissingSecret() throws Exception {
        assertRejected(run(enabledFilter(), cloudFrontRequest()));
    }

    @Test
    @DisplayName("비밀값이 설정되지 않은 환경에서는 막지 않고, CloudFront-Viewer-Address를 믿지 않고 원격 주소로 센다")
    void countsByRemoteAddrWhenSecretNotConfigured() throws Exception {
        MockHttpServletRequest request = cloudFrontRequest();
        request.addHeader(OriginSecretFilter.HEADER, SECRET);

        MockHttpServletResponse response = run(appFilter, request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute(ClientIpResolver.TRUSTED_PROXY_ATTRIBUTE))
                .isNull();
        assertThat(redisTemplate.hasKey(key(CLOUDFRONT_IP))).isTrue();
        assertThat(redisTemplate.hasKey(key(VIEWER_IP))).isFalse();
    }

    private void assertRejected(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("\"code\":\"ACCESS_DENIED\"");
        assertThat(counted).hasValue(0);
        assertThat(redisTemplate.keys("rate:" + name + ":*")).isEmpty();
    }

    private OriginSecretFilter enabledFilter() {
        return new OriginSecretFilter(new OriginSecretProperties(true, SECRET), errorResponseWriter);
    }

    /** 필터 뒤에 IP 기준 호출 제한을 거는 서블릿을 두고 요청을 보낸다. */
    private MockHttpServletResponse run(OriginSecretFilter filter, MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        HttpServlet servlet = new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse res) {
                rateLimiter.checkIp(name, req, LIMIT);
                counted.incrementAndGet();
            }
        };
        filter.doFilter(request, response, new MockFilterChain(servlet));
        return response;
    }

    private static MockHttpServletRequest cloudFrontRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr(CLOUDFRONT_IP);
        request.addHeader(ClientIpResolver.VIEWER_ADDRESS_HEADER, VIEWER_IP + ":46532");
        return request;
    }

    private String key(String ip) {
        return "rate:" + name + ":ip:" + ip;
    }
}
