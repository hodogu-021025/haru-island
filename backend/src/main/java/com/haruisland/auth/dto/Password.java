package com.haruisland.auth.dto;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;

/**
 * 가입할 때 정하는 비밀번호 규칙: 8~64자 <b>그리고</b> UTF-8로 72바이트 이하.
 *
 * <p>BCrypt는 앞 72바이트까지만 쓰고, Spring Security 7은 더 긴 비밀번호를 해시하지 않고 예외를 던진다. 한글(3바이트)이나 이모지(4바이트)가
 * 섞이면 64자 안이어도 72바이트를 넘을 수 있어서 글자 수와 따로 센다. 비어 있는 값은 통과시키므로 필수 여부는 {@code @NotBlank}로 따로 건다
 * (한 입력칸에 에러 문구가 둘 나오지 않게).
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = Password.Validator.class)
public @interface Password {

    /** BCrypt가 보는 최대 길이 (UTF-8 바이트). 로그인도 이 값을 넘는 비밀번호는 비교하지 않는다. */
    int MAX_BYTES = 72;

    String message() default "비밀번호를 확인해 주세요";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<Password, String> {

        static final int MIN_LENGTH = 8;
        static final int MAX_LENGTH = 64;

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null || value.isBlank()) {
                return true;
            }
            int length = value.codePointCount(0, value.length());
            if (length < MIN_LENGTH || length > MAX_LENGTH) {
                return reject(context, "비밀번호는 8~64자여야 합니다");
            }
            if (value.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
                return reject(context, "비밀번호가 너무 깁니다. 한글·이모지를 줄여 주세요");
            }
            return true;
        }

        private static boolean reject(ConstraintValidatorContext context, String message) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
            return false;
        }
    }
}
