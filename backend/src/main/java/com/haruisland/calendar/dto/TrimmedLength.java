package com.haruisland.calendar.dto;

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
 * 앞뒤 공백을 뺀 뒤 글자(코드 포인트) 수가 {@link #max()} 이하인지. 이모지도 한 글자로 센다.
 *
 * <p>{@link ScheduleTitle}과 같은 기준이다. 저장할 때 앞뒤 공백을 빼는 값(여행 제목, 장소 이름·주소·메모)에 붙인다. 비어 있는 값은 통과시키므로
 * 필수 여부는 {@code @NotBlankText}로 따로 건다.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = TrimmedLength.Validator.class)
public @interface TrimmedLength {

    int max();

    String message();

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<TrimmedLength, String> {

        private int max;

        @Override
        public void initialize(TrimmedLength annotation) {
            this.max = annotation.max();
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            String stripped = value.strip();
            return stripped.codePointCount(0, stripped.length()) <= max;
        }
    }
}
