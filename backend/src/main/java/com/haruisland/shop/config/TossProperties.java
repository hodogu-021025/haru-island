package com.haruisland.shop.config;

import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 토스페이먼츠 설정 ({@code app.toss.*}).
 *
 * @param secretKey 결제위젯 연동 시크릿 키 ({@code test_gsk_...}). 서버에만 둔다. 비어 있으면 앱은 뜨고 결제 승인만 실패한다.
 * @param baseUrl 토스 API 주소
 * @param connectTimeout 연결을 기다리는 최대 시간
 * @param readTimeout 응답을 기다리는 최대 시간. 넘으면 결과를 모르는 것으로 보고 결제 조회로 확인한다.
 */
@Validated
@ConfigurationProperties(prefix = "app.toss")
public record TossProperties(
        String secretKey,
        @NotNull URI baseUrl,
        @NotNull Duration connectTimeout,
        @NotNull Duration readTimeout) {

    public boolean hasSecretKey() {
        return secretKey != null && !secretKey.isBlank();
    }

    /** record가 만드는 toString은 시크릿 키를 그대로 찍는다. 설정 객체가 로그에 찍혀도 키가 새지 않게 가린다. */
    @Override
    public String toString() {
        return "TossProperties[secretKey=****, baseUrl=" + baseUrl + ", connectTimeout=" + connectTimeout
                + ", readTimeout=" + readTimeout + "]";
    }
}
