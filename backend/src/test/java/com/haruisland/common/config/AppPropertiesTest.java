package com.haruisland.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AppPropertiesTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    private static int violations(List<String> allowedOrigins, String frontBaseUrl) {
        return VALIDATOR
                .validate(new AppProperties(allowedOrigins, frontBaseUrl))
                .size();
    }

    @Test
    @DisplayName("로컬 주소와 CloudFront 주소는 통과한다")
    void acceptsValidOrigins() {
        assertThat(violations(List.of("http://localhost:5173"), "http://localhost:5173"))
                .isZero();
        assertThat(violations(
                        List.of("https://d1234abcd.cloudfront.net", "http://localhost:5173"),
                        "https://d1234abcd.cloudfront.net"))
                .isZero();
    }

    @Test
    @DisplayName("환경변수가 빠져 ${...} 글자가 그대로 들어오면 거부한다")
    void rejectsUnresolvedPlaceholder() {
        assertThat(violations(List.of("${APP_ALLOWED_ORIGINS}"), "https://d1234abcd.cloudfront.net"))
                .isEqualTo(1);
        assertThat(violations(List.of("https://d1234abcd.cloudfront.net"), "${APP_FRONT_BASE_URL}"))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("끝에 '/'나 경로가 붙은 주소는 거부한다 (브라우저의 Origin과 맞지 않음)")
    void rejectsTrailingSlashAndPath() {
        assertThat(violations(List.of("https://d1234abcd.cloudfront.net/"), "https://d1234abcd.cloudfront.net"))
                .isEqualTo(1);
        assertThat(violations(List.of("https://d1234abcd.cloudfront.net"), "https://d1234abcd.cloudfront.net/app"))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("빈 목록, 빈 값, 프로토콜 없는 주소는 거부한다")
    void rejectsEmptyAndSchemeless() {
        assertThat(violations(List.of(), "http://localhost:5173")).isEqualTo(1);
        assertThat(violations(List.of("http://localhost:5173"), null)).isEqualTo(1);
        assertThat(violations(List.of("http://localhost:5173"), "")).isEqualTo(1);
        assertThat(violations(List.of("localhost:5173"), "http://localhost:5173"))
                .isEqualTo(1);
    }
}
