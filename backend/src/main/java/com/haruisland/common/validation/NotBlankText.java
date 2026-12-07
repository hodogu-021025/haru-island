package com.haruisland.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 앞뒤 공백을 {@link String#strip()}으로 뺀 뒤 한 글자 이상인지. null도 통과하지 않는다.
 *
 * <p>{@code @NotBlank}는 {@code trim()} 기준이라 U+0020 이하만 공백으로 본다. 그래서 전각 공백(U+3000) 같은 유니코드 공백만 든 값이
 * 통과한 뒤, 저장할 때 {@code strip()}으로 비어 버려 500(엔티티의 null 검사)이나 409(DB의 길이 CHECK)로 끝난다. 저장할 때 앞뒤 공백을
 * 빼는 필수 입력칸에는 {@code @NotBlank} 대신 이것을 붙여 400 {@code INVALID_INPUT}으로 막는다.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = NotBlankText.Validator.class)
public @interface NotBlankText {

    String message();

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NotBlankText, String> {

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            return value != null && !value.isBlank();
        }
    }
}
