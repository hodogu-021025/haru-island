package com.haruisland.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class JwtPropertiesTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();
    private static final Duration ACCESS = Duration.ofMinutes(30);
    private static final Duration REFRESH = Duration.ofDays(14);

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    private static int violations(String secret) {
        return VALIDATOR.validate(new JwtProperties(secret, ACCESS, REFRESH)).size();
    }

    @Test
    @DisplayName("서명 키는 32바이트부터 통과한다 (글자 수가 아니라 UTF-8 바이트)")
    void requiresThirtyTwoBytes() {
        assertThat(violations("a".repeat(32))).isZero();
        assertThat(violations("a".repeat(31))).isEqualTo(1);
        assertThat(violations("가".repeat(11))).as("한글 11자 = 33바이트").isZero();
        assertThat(violations("")).isEqualTo(1);
    }

    @Test
    @DisplayName("환경변수가 빠져 ${...} 글자가 그대로 들어오면 길이와 상관없이 거부한다")
    void rejectsUnresolvedPlaceholder() {
        assertThat(violations("${JWT_SECRET}")).isEqualTo(1);
        assertThat(violations("${SOME_VERY_LONG_ENVIRONMENT_VARIABLE_NAME}")).isEqualTo(1);
    }

    @Test
    @DisplayName("값이 빠지거나 수명이 0 이하면 거부한다")
    void rejectsMissingValues() {
        String secret = "a".repeat(32);
        assertThat(violations(null)).isEqualTo(1);
        assertThat(VALIDATOR.validate(new JwtProperties(secret, null, REFRESH))).hasSize(1);
        assertThat(VALIDATOR.validate(new JwtProperties(secret, ACCESS, Duration.ZERO)))
                .hasSize(1);
    }

    @Test
    @DisplayName("문자열로 바꿔도 서명 키가 보이지 않는다")
    void hidesSecret() {
        String secret = "s3cret-".repeat(6);
        assertThat(new JwtProperties(secret, ACCESS, REFRESH).toString())
                .doesNotContain("s3cret")
                .contains("PT30M");
    }
}
