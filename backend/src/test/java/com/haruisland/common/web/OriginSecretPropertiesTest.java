package com.haruisland.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OriginSecretPropertiesTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();
    private static final String GOOD = "Zm9vYmFyLWJhei1xdXV4LTAxMjM0NTY3ODkrL0FCQ0RFRkdISUpLTE1O";

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    private static int violations(boolean required, String value) {
        return VALIDATOR.validate(new OriginSecretProperties(required, value)).size();
    }

    @Test
    @DisplayName("로컬처럼 꼭 있지 않아도 되면 비어 있어도 뜨고, 검사는 꺼진다")
    void optionalEmptyIsDisabled() {
        assertThat(violations(false, "")).isZero();
        assertThat(violations(false, null)).isZero();
        assertThat(new OriginSecretProperties(false, "").enabled()).isFalse();
    }

    @Test
    @DisplayName("운영처럼 꼭 있어야 하면 비어 있을 때 서버가 뜨지 않는다")
    void requiredEmptyFails() {
        assertThat(violations(true, "")).isEqualTo(1);
        assertThat(violations(true, null)).isEqualTo(1);
    }

    @Test
    @DisplayName("openssl rand -base64 48 형태의 값은 통과한다")
    void acceptsBase64() {
        assertThat(violations(true, GOOD)).isZero();
        assertThat(violations(false, GOOD)).isZero();
        assertThat(new OriginSecretProperties(true, GOOD).enabled()).isTrue();
    }

    @Test
    @DisplayName("짧거나, 환경변수가 빠져 ${...} 글자가 들어오거나, 헤더에 넣기 어려운 글자가 있으면 거부한다")
    void rejectsBadValues() {
        assertThat(violations(false, "a".repeat(31))).isEqualTo(1);
        assertThat(violations(true, "${ORIGIN_SECRET_WITH_A_VERY_LONG_ENVIRONMENT_NAME}"))
                .isEqualTo(1);
        assertThat(violations(true, "a".repeat(20) + " " + "b".repeat(20))).isEqualTo(1);
    }

    @Test
    @DisplayName("문자열로 바꿔도 비밀값이 보이지 않는다")
    void hidesValue() {
        assertThat(new OriginSecretProperties(true, GOOD).toString())
                .doesNotContain(GOOD)
                .contains("****");
    }
}
