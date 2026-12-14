package com.haruisland.common.security;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 토큰 설정 ({@code app.jwt.*}). 값이 빠지거나 서명 키가 짧으면 서버가 뜰 때 바로 실패한다.
 *
 * @param secret 서명 키 (환경변수 {@code JWT_SECRET}). HS256에 필요한 32바이트 이상
 * @param accessTokenTtl Access Token 수명
 * @param refreshTokenTtl Refresh Token 수명. Redis TTL, 쿠키 Max-Age와 같다
 */
@Validated
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        String secret,
        @NotNull @DurationMin(seconds = 1) Duration accessTokenTtl,
        @NotNull @DurationMin(seconds = 1) Duration refreshTokenTtl) {

    static final int MIN_SECRET_BYTES = 32;

    /**
     * 비어 있는지만 보면 안 된다. 환경변수가 빠지면 Spring은 {@code ${JWT_SECRET}} 글자를 그대로 넣어서, 누구나 아는 값으로 토큰을
     * 서명하게 된다.
     */
    @AssertTrue(message = "app.jwt.secret은 32바이트 이상이어야 합니다. .env(운영은 환경변수)에 JWT_SECRET을 넣었는지 확인하세요")
    public boolean isSecretUsable() {
        return secret != null
                && !secret.startsWith("${")
                && secret.getBytes(StandardCharsets.UTF_8).length >= MIN_SECRET_BYTES;
    }

    /** 토큰을 서명하고 검증하는 키. 발급(auth)과 검증(common)이 같은 키를 쓴다. */
    public SecretKey signingKey() {
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    /** record 기본 toString은 서명 키를 그대로 보여 주므로 가린다. */
    @Override
    public String toString() {
        return "JwtProperties[secret=****, accessTokenTtl=" + accessTokenTtl + ", refreshTokenTtl=" + refreshTokenTtl
                + "]";
    }
}
