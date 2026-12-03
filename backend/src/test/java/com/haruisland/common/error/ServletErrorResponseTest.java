package com.haruisland.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.support.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * 컨트롤러까지 오지 못하고 서블릿 컨테이너가 /error로 넘기는 오류를 실제 서버로 확인한다.
 *
 * <p>MockMvc는 이 경로(ERROR 디스패치)를 재현하지 못한다.
 */
@IntegrationTest
class ServletErrorResponseTest {

    @LocalServerPort
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("보안 필터가 거부한 주소(';' 포함)는 401로 가려지지 않고 우리 형식의 400이다")
    void rejectedUrlIsBadRequest() throws Exception {
        HttpResponse<String> response = get("/api/a;b");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("\"code\":\"INVALID_INPUT\"");
    }

    @Test
    @DisplayName("주소로 /error를 직접 부르면 로그인이 필요하다")
    void errorPathItselfNeedsLogin() throws Exception {
        HttpResponse<String> response = get("/error");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("\"code\":\"ACCESS_TOKEN_INVALID\"");
    }

    @Test
    @DisplayName("로그인하지 않은 요청은 실제 서버에서도 우리 형식의 401이다")
    void unauthenticatedOverRealServer() throws Exception {
        HttpResponse<String> response = get("/api/islands/me");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("X-Request-Id")).isPresent();
    }
}
