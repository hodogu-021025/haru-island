package com.haruisland.shop.client;

import com.haruisland.shop.config.TossProperties;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 토스페이먼츠 결제 API를 부른다. 승인·조회는 서버에서만 하고, 시크릿 키는 이 클래스 밖으로 나가지 않는다.
 *
 * <p>예외를 던지지 않고 {@link TossResult}로 돌려준다: 토스가 4xx로 거절하면 {@code Rejected}, 시간 초과·5xx·연결 실패처럼 결과를 알 수
 * 없으면 {@code Unknown}.
 *
 * <p>테스트는 이 클래스를 {@code @MockitoBean}으로 바꾼다. 실제 토스를 부르지 않는다.
 */
@Slf4j
@Component
public class TossPaymentsClient {

    /**
     * 승인 요청에 4xx로 답했지만 거절이 아닌 코드. 결과를 모르는 것으로 보고 조회로 확인한다.
     *
     * <ul>
     *   <li>{@code ALREADY_PROCESSED_PAYMENT}: 같은 결제 키를 이미 승인함
     *   <li>{@code IDEMPOTENT_REQUEST_PROCESSING}(409): 같은 멱등키의 첫 요청이 아직 처리 중. 거절로 보면 주문이 FAILED가 되어, 첫 요청이
     *       승인을 받아도 재화를 넣지 못한다 (성공 화면 새로고침, React StrictMode의 effect 두 번 실행).
     * </ul>
     */
    private static final Set<String> NOT_REJECTED_CODES =
            Set.of("ALREADY_PROCESSED_PAYMENT", "IDEMPOTENT_REQUEST_PROCESSING");

    private final TossProperties properties;
    private final RestClient restClient;

    @Autowired
    public TossPaymentsClient(TossProperties properties) {
        this(properties, RestClient.builder().requestFactory(requestFactory(properties)));
    }

    /** 테스트가 가짜 HTTP 서버를 붙인 RestClient.Builder를 넘길 수 있게 열어 둔다. */
    TossPaymentsClient(TossProperties properties, RestClient.Builder builder) {
        this.properties = properties;
        this.restClient = builder.baseUrl(properties.baseUrl().toString())
                .defaultHeader(HttpHeaders.AUTHORIZATION, basicAuth(properties))
                .build();
    }

    private static JdkClientHttpRequestFactory requestFactory(TossProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());
        return requestFactory;
    }

    /**
     * 결제를 승인한다 ({@code POST /v1/payments/confirm}). {@code Idempotency-Key}에 주문 번호를 넣어서, 결과를 몰라 다시 불러도 두 번
     * 승인되지 않는다.
     */
    public TossResult confirm(String paymentKey, String orderId, long amount) {
        if (!properties.hasSecretKey()) {
            return notConfigured();
        }
        try {
            TossPayment payment = restClient
                    .post()
                    .uri("/v1/payments/confirm")
                    .header("Idempotency-Key", orderId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("paymentKey", paymentKey, "orderId", orderId, "amount", amount))
                    .retrieve()
                    .body(TossPayment.class);
            return toResult(payment);
        } catch (HttpClientErrorException e) {
            TossError error = readError(e);
            // 429(요청이 너무 많음)는 토스가 처리하지 않았다는 뜻일 뿐이라 거절로 보지 않는다.
            if (NOT_REJECTED_CODES.contains(error.code()) || e.getStatusCode().value() == 429) {
                return new TossResult.Unknown(error.code());
            }
            return new TossResult.Rejected(error.code(), error.message());
        } catch (RestClientException e) {
            log.warn("토스 결제 승인 결과를 모름: {}", e.toString());
            return new TossResult.Unknown(e.getClass().getSimpleName());
        }
    }

    /**
     * 결제 키로 결제 상태를 조회한다 ({@code GET /v1/payments/{paymentKey}}). 승인 결과를 모를 때 쓴다.
     *
     * <p>조회 요청 자체가 실패하면(4xx 포함) 거절이 아니라 {@code Unknown}이다. 조회가 안 된 것이지 결제가 안 된 것은 아니라서, 이때 주문을
     * 실패로 바꾸면 토스에서는 돈이 나갔는데 재화를 넣지 못하게 된다. 거절은 토스가 결제 상태(ABORTED 등)로 분명히 알려 줄 때만이다.
     */
    public TossResult lookup(String paymentKey) {
        if (!properties.hasSecretKey()) {
            return notConfigured();
        }
        try {
            TossPayment payment = restClient
                    .get()
                    .uri("/v1/payments/{paymentKey}", paymentKey)
                    .retrieve()
                    .body(TossPayment.class);
            return toResult(payment);
        } catch (RestClientException e) {
            log.warn("토스 결제 조회 실패: {}", e.toString());
            return new TossResult.Unknown(e.getClass().getSimpleName());
        }
    }

    private static TossResult toResult(TossPayment payment) {
        if (payment == null || payment.status() == null) {
            return new TossResult.Unknown("EMPTY_RESPONSE");
        }
        return switch (payment.status()) {
            case "DONE" -> {
                if (payment.totalAmount() == null) {
                    yield new TossResult.Unknown("NO_TOTAL_AMOUNT");
                }
                try {
                    yield new TossResult.Approved(
                            payment.paymentKey(),
                            payment.orderId(),
                            payment.totalAmount(),
                            OffsetDateTime.parse(payment.approvedAt()).toInstant());
                } catch (DateTimeParseException | NullPointerException e) {
                    yield new TossResult.Unknown("BAD_APPROVED_AT");
                }
            }
            // 아직 처리 중인 상태. 조금 뒤 다시 확인해야 한다.
            case "READY", "IN_PROGRESS" -> new TossResult.Unknown(payment.status());
            // ABORTED, EXPIRED, CANCELED 등: 승인되지 않았다.
            default -> new TossResult.Rejected(payment.status(), "결제가 완료되지 않았습니다");
        };
    }

    private static TossError readError(HttpClientErrorException e) {
        try {
            TossError error = e.getResponseBodyAs(TossError.class);
            if (error != null && error.code() != null) {
                return error;
            }
        } catch (RuntimeException ignored) {
            // 본문이 JSON이 아니면 아래 기본값을 쓴다.
        }
        return new TossError("HTTP_" + e.getStatusCode().value(), "결제를 승인하지 못했습니다");
    }

    private static TossResult notConfigured() {
        log.warn("TOSS_SECRET_KEY가 없어 토스를 부르지 않음");
        return new TossResult.Rejected("TOSS_NOT_CONFIGURED", "결제 설정이 아직 되어 있지 않습니다");
    }

    /** 토스 인증: 시크릿 키 뒤에 콜론을 붙여 Base64로 바꾼다 (비밀번호 없음). */
    private static String basicAuth(TossProperties properties) {
        String key = properties.hasSecretKey() ? properties.secretKey() : "";
        return "Basic " + Base64.getEncoder().encodeToString((key + ":").getBytes(StandardCharsets.UTF_8));
    }

    /** 토스 Payment 객체에서 쓰는 필드만. */
    // 상태에 따라 없는 필드가 있어서(예: 취소된 결제의 승인 시각) 모두 null일 수 있는 타입으로 받는다.
    record TossPayment(String paymentKey, String orderId, String status, Long totalAmount, String approvedAt) {}

    /** 토스 에러 응답. */
    record TossError(String code, String message) {}
}
