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
 * 토스페이먼츠 결제 API를 부른다. 승인·조회·취소는 서버에서만 하고, 시크릿 키는 이 클래스 밖으로 나가지 않는다.
 *
 * <p>예외를 던지지 않고 {@link TossResult}(승인·조회)나 {@link TossCancelResult}(취소)로 돌려준다: 토스가 4xx로 거절하면
 * {@code Rejected}, 시간 초과·5xx·연결 실패처럼 결과를 알 수 없으면 {@code Unknown}.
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

    private static final String NOT_CONFIGURED_CODE = "TOSS_NOT_CONFIGURED";
    private static final String NOT_CONFIGURED_MESSAGE = "결제 설정이 아직 되어 있지 않습니다";

    /** 조회한 결제가 이 주문의 것이 아니다. 결과를 모르는 것으로 보고 주문을 그대로 둔다. */
    static final String ORDER_MISMATCH_CODE = "ORDER_MISMATCH";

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
            TossError error = readError(e, "결제를 승인하지 못했습니다");
            // 429(요청이 너무 많음)는 토스가 처리하지 않았다는 뜻일 뿐이라 거절로 보지 않는다.
            if (NOT_REJECTED_CODES.contains(error.code()) || e.getStatusCode().value() == 429) {
                return new TossResult.Unknown(error.code());
            }
            // 거절 사유는 여기서만 알 수 있다. 남기지 않으면 키를 잘못 넣었을 때(UNAUTHORIZED_KEY) 모든 충전이 실패하는데 로그에 흔적이 없다.
            log.warn(
                    "토스가 결제 승인을 거절함: orderId={}, status={}, code={}",
                    orderId,
                    e.getStatusCode().value(),
                    error.code());
            return new TossResult.Rejected(error.code(), error.message());
        } catch (RestClientException e) {
            log.warn("토스 결제 승인 결과를 모름: {}", e.getClass().getSimpleName()); // 예외 메시지에는 요청 주소(결제 키)가 들어 있어 남기지 않는다
            return new TossResult.Unknown(e.getClass().getSimpleName());
        }
    }

    /**
     * 결제 키로 결제 상태를 조회한다 ({@code GET /v1/payments/{paymentKey}}). 승인 결과를 모를 때 쓴다.
     *
     * <p>조회 요청 자체가 실패하면(4xx 포함) 거절이 아니라 {@code Unknown}이다. 조회가 안 된 것이지 결제가 안 된 것은 아니라서, 이때 주문을
     * 실패로 바꾸면 토스에서는 돈이 나갔는데 재화를 넣지 못하게 된다. 거절은 토스가 결제 상태(ABORTED 등)로 분명히 알려 줄 때만이다.
     *
     * <p>조회한 결제의 주문 번호가 {@code orderId}와 다르면 {@code Unknown}이다. 다른 주문의 결제 키를 보낸 경우라서, 그 결제가 거절됐다고
     * 이 주문을 실패로 바꾸면 안 된다 (이 주문의 결제는 아직 진행 중일 수 있다).
     */
    public TossResult lookup(String paymentKey, String orderId) {
        if (!properties.hasSecretKey()) {
            return notConfigured();
        }
        try {
            TossPayment payment = fetch(paymentKey);
            if (payment != null && !orderId.equals(payment.orderId())) {
                log.warn("토스 결제 조회 결과의 주문 번호가 다름: orderId={}, tossOrderId={}", orderId, payment.orderId());
                return new TossResult.Unknown(ORDER_MISMATCH_CODE);
            }
            return toResult(payment);
        } catch (RestClientException e) {
            log.warn("토스 결제 조회 실패: {}", e.getClass().getSimpleName()); // 예외 메시지에는 요청 주소(결제 키)가 들어 있어 남기지 않는다
            return new TossResult.Unknown(e.getClass().getSimpleName());
        }
    }

    /**
     * 결제 전액을 취소한다 ({@code POST /v1/payments/{paymentKey}/cancel}). 결과를 몰라 다시 부를 때는 같은 {@code idempotencyKey}와
     * 같은 사유를 넘긴다: 첫 요청이 처리됐으면 그 결과를 돌려받고, 아니면 이번에 처리된다.
     *
     * <p>이미 취소된 결제라는 응답({@code ALREADY_CANCELED_PAYMENT})은 취소됨으로 본다. 같은 멱등키의 첫 요청이 처리 중이라는 409와 429는
     * 거절이 아니라 결과를 모르는 것이다.
     */
    public TossCancelResult cancel(String paymentKey, String idempotencyKey, String cancelReason) {
        if (!properties.hasSecretKey()) {
            log.warn("TOSS_SECRET_KEY가 없어 토스를 부르지 않음");
            return new TossCancelResult.Rejected(NOT_CONFIGURED_CODE, NOT_CONFIGURED_MESSAGE);
        }
        try {
            TossPayment payment = restClient
                    .post()
                    .uri("/v1/payments/{paymentKey}/cancel", paymentKey)
                    .header("Idempotency-Key", idempotencyKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("cancelReason", cancelReason))
                    .retrieve()
                    .body(TossPayment.class);
            if (payment != null && "CANCELED".equals(payment.status())) {
                return new TossCancelResult.Canceled();
            }
            // 전액 취소에 2xx로 답했는데 CANCELED가 아니면(부분 취소 등) 무엇이 됐는지 확실하지 않다.
            return new TossCancelResult.Unknown(payment == null ? "EMPTY_RESPONSE" : payment.status());
        } catch (HttpClientErrorException e) {
            TossError error = readError(e, "결제를 취소하지 못했습니다");
            if ("ALREADY_CANCELED_PAYMENT".equals(error.code())) {
                return new TossCancelResult.Canceled();
            }
            if ("IDEMPOTENT_REQUEST_PROCESSING".equals(error.code())
                    || e.getStatusCode().value() == 429) {
                return new TossCancelResult.Unknown(error.code());
            }
            log.warn("토스가 결제 취소를 거절함: status={}, code={}", e.getStatusCode().value(), error.code());
            return new TossCancelResult.Rejected(error.code(), error.message());
        } catch (RestClientException e) {
            log.warn("토스 결제 취소 결과를 모름: {}", e.getClass().getSimpleName()); // 예외 메시지에는 요청 주소(결제 키)가 들어 있어 남기지 않는다
            return new TossCancelResult.Unknown(e.getClass().getSimpleName());
        }
    }

    /**
     * 결제가 취소됐는지 조회한다. 취소 요청이 거절됐을 때, 회수한 재화를 되돌리기 전에 정말 취소되지 않았는지 확인하려고 쓴다.
     *
     * <p>토스 상태가 CANCELED면 취소됨, DONE이면 취소되지 않음, 그 밖의 상태나 조회 실패는 결과를 모름이다.
     */
    public TossCancelResult cancelStatus(String paymentKey) {
        if (!properties.hasSecretKey()) {
            // 키가 없으면 취소 요청도 보내지 못했으므로 취소되지 않은 것이 확실하다.
            return new TossCancelResult.Rejected(NOT_CONFIGURED_CODE, NOT_CONFIGURED_MESSAGE);
        }
        try {
            TossPayment payment = fetch(paymentKey);
            String status = payment == null ? null : payment.status();
            if ("CANCELED".equals(status)) {
                return new TossCancelResult.Canceled();
            }
            if ("DONE".equals(status)) {
                return new TossCancelResult.Rejected("DONE", "결제가 취소되지 않았습니다");
            }
            return new TossCancelResult.Unknown(status == null ? "EMPTY_RESPONSE" : status);
        } catch (RestClientException e) {
            log.warn("토스 결제 조회 실패: {}", e.getClass().getSimpleName()); // 예외 메시지에는 요청 주소(결제 키)가 들어 있어 남기지 않는다
            return new TossCancelResult.Unknown(e.getClass().getSimpleName());
        }
    }

    private TossPayment fetch(String paymentKey) {
        return restClient
                .get()
                .uri("/v1/payments/{paymentKey}", paymentKey)
                .retrieve()
                .body(TossPayment.class);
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

    private static TossError readError(HttpClientErrorException e, String defaultMessage) {
        try {
            TossError error = e.getResponseBodyAs(TossError.class);
            if (error != null && error.code() != null) {
                // 토스가 code만 주고 message를 비우면 응답 문구가 null이 되므로 기본 문구로 채운다.
                return error.message() == null || error.message().isBlank()
                        ? new TossError(error.code(), defaultMessage)
                        : error;
            }
        } catch (RuntimeException ignored) {
            // 본문이 JSON이 아니면 아래 기본값을 쓴다.
        }
        return new TossError("HTTP_" + e.getStatusCode().value(), defaultMessage);
    }

    private static TossResult notConfigured() {
        log.warn("TOSS_SECRET_KEY가 없어 토스를 부르지 않음");
        return new TossResult.Rejected(NOT_CONFIGURED_CODE, NOT_CONFIGURED_MESSAGE);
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
