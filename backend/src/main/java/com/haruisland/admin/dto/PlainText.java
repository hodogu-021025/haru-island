package com.haruisland.admin.dto;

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
 * 문의·공지처럼 일반 텍스트로만 보여 주는 글의 규칙: 앞뒤 공백을 뺀 뒤 1자 이상 {@link #max()}자 이하 (이모지도 한 글자), 제어 문자 없음.
 *
 * <p>{@link #singleLine()}이면 제어 문자와 줄·문단 구분 문자(U+2028, U+2029)를 하나도 받지 않고(일정 제목의 {@code \R} 검사와 같은 기준), 아니면
 * 줄바꿈·탭과 줄·문단 구분 문자만 받는다. NUL은 PostgreSQL이 저장하지 못해 409로 끝나므로 여기서
 * 400으로 막는다. DB 제약(앞뒤 공백 없음, 1자 이상)과 같은 기준으로 센다. 저장은 엔티티가 앞뒤 공백을 빼고 한다. null은 통과하지 않는다.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = PlainText.Validator.class)
public @interface PlainText {

    int max();

    boolean singleLine() default false;

    String message() default "{max}자 이하로 입력해 주세요";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PlainText, String> {

        private static final int LINE_SEPARATOR = 0x2028;
        private static final int PARAGRAPH_SEPARATOR = 0x2029;

        private int max;
        private boolean singleLine;

        @Override
        public void initialize(PlainText annotation) {
            this.max = annotation.max();
            this.singleLine = annotation.singleLine();
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return false;
            }
            String text = value.strip();
            if (text.isEmpty() || text.codePoints().anyMatch(this::isForbidden)) {
                return false;
            }
            return text.codePointCount(0, text.length()) <= max;
        }

        private boolean isForbidden(int codePoint) {
            if (codePoint == LINE_SEPARATOR || codePoint == PARAGRAPH_SEPARATOR) {
                return singleLine;
            }
            if (!Character.isISOControl(codePoint)) {
                return false;
            }
            return singleLine || (codePoint != '\n' && codePoint != '\r' && codePoint != '\t');
        }
    }
}
