package com.haruisland.common.web;

import jakarta.validation.constraints.AssertTrue;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 원본 비밀 헤더 설정 ({@code app.origin-secret.*}). CloudFront가 원본(EC2)으로 보내는 요청에 붙이는 비밀값이다.
 *
 * <p>비밀값이 비어 있으면 검사하지 않는다 (로컬, 테스트). 운영은 {@code required=true}라서 값이 빠지거나 형식이 틀리면 서버가 뜨지 않는다.
 * 검사 없이 뜨면 모든 요청이 CloudFront IP 하나로 세어져 호출 제한이 사용자 모두를 함께 막기 때문이다.
 *
 * @param required 비밀값이 꼭 있어야 하는지 (운영 {@code true})
 * @param value 비밀값 (환경변수 {@code ORIGIN_SECRET}). 32자 이상의 base64·base64url 글자
 */
@Validated
@ConfigurationProperties(prefix = "app.origin-secret")
public record OriginSecretProperties(boolean required, String value) {

    /**
     * {@code openssl rand -base64 48}로 만든 값이 통과한다. 환경변수가 빠져 {@code ${ORIGIN_SECRET}} 글자가 그대로 들어오면 {@code $},
     * {@code {}} 때문에 통과하지 못한다.
     */
    static final Pattern VALUE = Pattern.compile("^[A-Za-z0-9+/=_-]{32,256}$");

    @AssertTrue(message = "app.origin-secret.value는 32자 이상의 base64 글자여야 합니다. 운영 환경변수에 ORIGIN_SECRET을 넣었는지 확인하세요")
    public boolean isValueUsable() {
        if (!enabled()) {
            return !required;
        }
        return VALUE.matcher(value).matches();
    }

    /** 비밀값이 있어서 검사를 하는지 */
    public boolean enabled() {
        return value != null && !value.isEmpty();
    }

    /** record 기본 toString은 비밀값을 그대로 보여 주므로 가린다. */
    @Override
    public String toString() {
        return "OriginSecretProperties[required=" + required + ", value=" + (enabled() ? "****" : "") + "]";
    }
}
