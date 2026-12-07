package com.haruisland.shop.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests;

import com.haruisland.shop.config.TossProperties;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** 토스 API 요청 모양과 응답 해석. 실제 토스 대신 가짜 HTTP 서버로 확인한다. */
class TossPaymentsClientTest {

    private static final String SECRET_KEY = "test_gsk_unit";
    private static final String BASE_URL = "https://toss.test";

    private MockRestServiceServer server;
    private TossPaymentsClient client;

    @BeforeEach
    void setUp() {
        client = clientWith(SECRET_KEY);
    }

    @Test
    @DisplayName("승인: 시크릿 키 인증, 주문 번호를 Idempotency-Key로, 금액을 본문에 넣어 보내고 DONE이면 승인됨")
    void confirmApproved() {
        String expectedAuth =
                "Basic " + Base64.getEncoder().encodeToString((SECRET_KEY + ":").getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo(BASE_URL + "/v1/payments/confirm"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, expectedAuth))
                .andExpect(header("Idempotency-Key", "haru_order1"))
                .andExpect(jsonPath("$.paymentKey").value("pk_1"))
                .andExpect(jsonPath("$.orderId").value("haru_order1"))
                .andExpect(jsonPath("$.amount").value(1000))
                .andRespond(withSuccess("""
                        {"paymentKey":"pk_1","orderId":"haru_order1","status":"DONE","totalAmount":1000,
                         "approvedAt":"2026-12-04T17:00:00+09:00","method":"카드","card":{"number":"1234****"}}
                        """, MediaType.APPLICATION_JSON));

        TossResult result = client.confirm("pk_1", "haru_order1", 1000);

        assertThat(result)
                .isEqualTo(new TossResult.Approved("pk_1", "haru_order1", 1000, Instant.parse("2026-12-04T08:00:00Z")));
        server.verify();
    }

    @Test
    @DisplayName("승인: 토스가 4xx로 거절하면 토스의 코드와 문구를 돌려준다")
    void confirmRejected() {
        server.expect(requestTo(BASE_URL + "/v1/payments/confirm"))
                .andRespond(withBadRequest()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"REJECT_CARD_COMPANY\",\"message\":\"카드사에서 거절했습니다\"}"));

        assertThat(client.confirm("pk_1", "haru_order1", 1000))
                .isEqualTo(new TossResult.Rejected("REJECT_CARD_COMPANY", "카드사에서 거절했습니다"));
    }

    @Test
    @DisplayName("승인: 이미 처리된 결제라는 응답, 토스 서버 오류, 429는 결과를 모르는 것으로 본다")
    void confirmUnknown() {
        server.expect(requestTo(BASE_URL + "/v1/payments/confirm"))
                .andRespond(withBadRequest()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"ALREADY_PROCESSED_PAYMENT\",\"message\":\"이미 처리된 결제 입니다.\"}"));
        assertThat(client.confirm("pk_1", "haru_order1", 1000)).isInstanceOf(TossResult.Unknown.class);

        server.reset();
        server.expect(requestTo(BASE_URL + "/v1/payments/confirm")).andRespond(withServerError());
        assertThat(client.confirm("pk_1", "haru_order1", 1000)).isInstanceOf(TossResult.Unknown.class);

        server.reset();
        server.expect(requestTo(BASE_URL + "/v1/payments/confirm"))
                .andRespond(withTooManyRequests()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"TOO_MANY_REQUESTS\",\"message\":\"요청이 너무 많습니다\"}"));
        assertThat(client.confirm("pk_1", "haru_order1", 1000)).isInstanceOf(TossResult.Unknown.class);
    }

    @Test
    @DisplayName("승인: 같은 멱등키의 첫 요청이 처리 중이라는 409는 거절이 아니라 결과를 모르는 것이다")
    void confirmIdempotentRequestProcessing() {
        server.expect(requestTo(BASE_URL + "/v1/payments/confirm"))
                .andRespond(withStatus(HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"IDEMPOTENT_REQUEST_PROCESSING\",\"message\":\"이전 요청이 처리 중입니다.\"}"));

        assertThat(client.confirm("pk_1", "haru_order1", 1000))
                .isEqualTo(new TossResult.Unknown("IDEMPOTENT_REQUEST_PROCESSING"));
    }

    @Test
    @DisplayName("조회 요청이 실패하면(4xx 포함) 거절이 아니라 결과를 모르는 것이다 (주문을 실패로 바꾸지 않게)")
    void lookupFailureIsUnknown() {
        server.expect(requestTo(BASE_URL + "/v1/payments/pk_1"))
                .andRespond(withTooManyRequests()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"TOO_MANY_REQUESTS\",\"message\":\"요청이 너무 많습니다\"}"));
        assertThat(client.lookup("pk_1")).isInstanceOf(TossResult.Unknown.class);

        server.reset();
        server.expect(requestTo(BASE_URL + "/v1/payments/pk_1"))
                .andRespond(withBadRequest()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"NOT_FOUND_PAYMENT\",\"message\":\"존재하지 않는 결제 입니다\"}"));
        assertThat(client.lookup("pk_1")).isInstanceOf(TossResult.Unknown.class);
    }

    @Test
    @DisplayName("조회: DONE이면 승인됨, 처리 중이면 모름, 그 밖의 상태는 거절됨")
    void lookup() {
        server.expect(requestTo(BASE_URL + "/v1/payments/pk_1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"paymentKey\":\"pk_1\",\"orderId\":\"o\",\"status\":\"DONE\",\"totalAmount\":1000,"
                                + "\"approvedAt\":\"2026-12-04T17:00:00+09:00\"}",
                        MediaType.APPLICATION_JSON));
        assertThat(client.lookup("pk_1")).isInstanceOf(TossResult.Approved.class);

        server.reset();
        server.expect(requestTo(BASE_URL + "/v1/payments/pk_1"))
                .andRespond(withSuccess("{\"status\":\"IN_PROGRESS\"}", MediaType.APPLICATION_JSON));
        assertThat(client.lookup("pk_1")).isEqualTo(new TossResult.Unknown("IN_PROGRESS"));

        server.reset();
        server.expect(requestTo(BASE_URL + "/v1/payments/pk_1"))
                .andRespond(withSuccess("{\"status\":\"ABORTED\"}", MediaType.APPLICATION_JSON));
        assertThat(client.lookup("pk_1")).isEqualTo(new TossResult.Rejected("ABORTED", "결제가 완료되지 않았습니다"));
    }

    @Test
    @DisplayName("시크릿 키가 없으면 토스를 부르지 않고 거절한다")
    void noSecretKey() {
        TossPaymentsClient withoutKey = clientWith("");

        assertThat(withoutKey.confirm("pk_1", "haru_order1", 1000))
                .isEqualTo(new TossResult.Rejected("TOSS_NOT_CONFIGURED", "결제 설정이 아직 되어 있지 않습니다"));
        server.verify();
    }

    private TossPaymentsClient clientWith(String secretKey) {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        TossProperties properties =
                new TossProperties(secretKey, URI.create(BASE_URL), Duration.ofSeconds(1), Duration.ofSeconds(1));
        return new TossPaymentsClient(properties, builder);
    }
}
