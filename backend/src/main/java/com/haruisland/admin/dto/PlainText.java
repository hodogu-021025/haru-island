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
import java.util.Set;

/**
 * 문의·공지처럼 일반 텍스트로만 보여 주는 글의 규칙: 앞뒤 공백을 뺀 뒤 1자 이상 {@link #max()}자 이하 (이모지도 한 글자), 제어 문자 없음.
 *
 * <p>{@link #singleLine()}이면 제어 문자와 줄·문단 구분 문자(U+2028, U+2029)를 하나도 받지 않고(일정 제목의 {@code \R} 검사와 같은 기준), 아니면
 * 줄바꿈·탭과 줄·문단 구분 문자만 받는다. NUL은 PostgreSQL이 저장하지 못해 409로 끝나므로 여기서
 * 400으로 막는다. DB 제약(앞뒤 공백 없음, 1자 이상)과 같은 기준으로 센다. 저장은 엔티티가 앞뒤 공백을 빼고 한다. null은 {@link #nullable()}일 때만 통과한다.
 *
 * <p>보이지 않는 글자(줄바꿈 없는 공백 U+00A0, 폭 없는 공백 U+200B, BOM U+FEFF, 한글 채움 문자 U+3164 등)로만 된 글도 받지 않는다.
 * {@link String#strip()}이 이 글자들을 빼지 않아 빈 제목·빈 답변이 그대로 저장되기 때문이다. 보이는 글자 사이에 섞인 것은 받는다.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = PlainText.Validator.class)
public @interface PlainText {

    int max();

    boolean singleLine() default false;

    /** 비워 둘 수 있는 값이면 true: null은 통과한다. 값이 있으면 같은 규칙으로 본다 (빈 글자나 공백만 있는 글은 막는다). */
    boolean nullable() default false;

    String message() default "{max}자 이하로 입력해 주세요";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PlainText, String> {

        private static final int LINE_SEPARATOR = 0x2028;
        private static final int PARAGRAPH_SEPARATOR = 0x2029;

        /** 글자(Lo)로 분류되지만 화면에 아무것도 그리지 않는 한글 채움 문자와 빈 점자. */
        private static final Set<Integer> BLANK_LETTERS = Set.of(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800);

        private int max;
        private boolean singleLine;
        private boolean nullable;

        @Override
        public void initialize(PlainText annotation) {
            this.max = annotation.max();
            this.singleLine = annotation.singleLine();
            this.nullable = annotation.nullable();
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return nullable;
            }
            String text = value.strip();
            if (text.codePoints().allMatch(Validator::isInvisible)
                    || text.codePoints().anyMatch(this::isForbidden)) {
                return false;
            }
            return text.codePointCount(0, text.length()) <= max;
        }

        /** 공백·서식 문자(Cf)·채움 문자처럼 보이는 것이 없는 글자. 빈 문자열이면 {@code allMatch}가 참이라 함께 막힌다. */
        private static boolean isInvisible(int codePoint) {
            return Character.isWhitespace(codePoint)
                    || Character.isSpaceChar(codePoint)
                    || Character.getType(codePoint) == Character.FORMAT
                    || BLANK_LETTERS.contains(codePoint);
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
