package com.haruisland.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {

    private final ClientIpResolver resolver = new ClientIpResolver();

    @ParameterizedTest
    @CsvSource({
        "203.0.113.7:46532, 203.0.113.7",
        "2001:db8::1:46532, 2001:db8::1",
        "[2001:db8::1]:46532, 2001:db8::1",
        "::1:8080, ::1"
    })
    void 헤더에서_포트를_떼고_IP만_꺼낸다(String header, String expected) {
        assertThat(ClientIpResolver.parseViewerAddress(header)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "203.0.113.7", "example.com:443", "999.1.1.1:80", ":80", "evil;rm:80"})
    void IP_형식이_아니면_null(String header) {
        assertThat(ClientIpResolver.parseViewerAddress(header)).isNull();
    }

    @Test
    void 원본_비밀_헤더를_통과한_요청이면_CloudFront_헤더의_IP를_쓴다() {
        MockHttpServletRequest request = cloudFrontRequest("203.0.113.7:46532");
        request.setAttribute(ClientIpResolver.TRUSTED_PROXY_ATTRIBUTE, true);

        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.7");
    }

    @Test
    void 통과_표시가_없으면_헤더를_믿지_않는다() {
        MockHttpServletRequest request = cloudFrontRequest("203.0.113.7:46532");

        assertThat(resolver.resolve(request)).isEqualTo("130.176.0.1");
    }

    @Test
    void 헤더가_이상하면_getRemoteAddr를_쓴다() {
        MockHttpServletRequest request = cloudFrontRequest("garbage");
        request.setAttribute(ClientIpResolver.TRUSTED_PROXY_ATTRIBUTE, true);

        assertThat(resolver.resolve(request)).isEqualTo("130.176.0.1");
    }

    @Test
    void X_Forwarded_For는_무시한다() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-For", "1.2.3.4");

        assertThat(resolver.resolve(request)).isEqualTo("127.0.0.1");
    }

    private static MockHttpServletRequest cloudFrontRequest(String viewerAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("130.176.0.1"); // CloudFront 서버 IP
        request.addHeader(ClientIpResolver.VIEWER_ADDRESS_HEADER, viewerAddress);
        return request;
    }
}
