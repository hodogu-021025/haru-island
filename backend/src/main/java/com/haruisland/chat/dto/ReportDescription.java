package com.haruisland.chat.dto;

import com.haruisland.chat.domain.Report;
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
 * 신고 설명 규칙: 앞뒤 공백을 뺀 뒤 {@link Report#DESCRIPTION_MAX_LENGTH}자 이하, 줄바꿈·탭 말고는 제어 문자 없음, 글자 방향을 바꾸는 문자
 * 없음. 글이 있으면 보이는 글자가 하나는 있어야 한다.
 *
 * <p>{@link ChatContent}와 같은 기준이고 길이만 다르다. {@code admin.dto.PlainText}가 이 일을 더 잘 하지만 다른 기능의 하위
 * 패키지라 쓸 수 없다 (ArchitectureRulesTest).
 *
 * <p>신고 설명은 선택이라 비어 있어도 통과한다. 빈 값은 엔티티가 null로 바꿔 저장한다. 관리자가 신고를 처리하며 쓰는 사유처럼
 * 꼭 있어야 하는 글은 {@link #required()}를 켠다.
 *
 * <p>보이지 않는 글자(줄바꿈 없는 공백 U+00A0, 폭 없는 공백 U+200B 등)로만 된 글은 선택이든 필수든 받지 않는다.
 * {@link String#strip()}이 이 글자들을 빼지 않아 엔티티가 null로 바꾸지 못하고, 관리자 화면에 빈 설명이 그대로 보인다. 글자 방향을 바꾸는
 * 문자(U+202E 등)도 받지 않는다. 관리자 화면에서 뒤의 글자를 뒤집어 보이게 한다.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ReportDescription.Validator.class)
public @interface ReportDescription {

    /**
     * 꼭 있어야 하는 글이면 true: null과 빈 글(공백만 있는 글 포함)을 막는다.
     *
     * <p>전각 공백(U+3000)만 있는 글도 앞뒤 공백을 빼면 빈 글이라 함께 막힌다. 보이지 않는 글자만 있는 글은 이 값과 상관없이 늘 막는다.
     */
    boolean required() default false;

    String message() default "신고 설명은 " + Report.DESCRIPTION_MAX_LENGTH + "자 이하여야 하고, 보이지 않는 문자는 쓸 수 없습니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ReportDescription, String> {

        /** 글자(Lo)로 분류되지만 화면에 아무것도 그리지 않는 한글 채움 문자와 빈 점자. */
        private static final Set<Integer> BLANK_LETTERS = Set.of(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800);

        private boolean required;

        @Override
        public void initialize(ReportDescription annotation) {
            this.required = annotation.required();
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return !required;
            }
            String description = value.strip();
            if (description.isEmpty()) {
                return !required;
            }
            if (description.codePoints().allMatch(Validator::isInvisible)) {
                return false;
            }
            if (description.codePoints().anyMatch(Validator::isForbidden)) {
                return false;
            }
            return description.codePointCount(0, description.length()) <= Report.DESCRIPTION_MAX_LENGTH;
        }

        /** 공백·서식 문자(Cf)·채움 문자처럼 화면에 보이는 것이 없는 글자. */
        private static boolean isInvisible(int codePoint) {
            return Character.isWhitespace(codePoint)
                    || Character.isSpaceChar(codePoint)
                    || Character.getType(codePoint) == Character.FORMAT
                    || BLANK_LETTERS.contains(codePoint);
        }

        /** 글자 방향을 바꾸는 문자와, 줄바꿈·탭을 뺀 제어 문자(NUL, 백스페이스, ESC 등)를 막는다. */
        private static boolean isForbidden(int codePoint) {
            if (isDirectionControl(codePoint)) {
                return true;
            }
            if (!Character.isISOControl(codePoint)) {
                return false;
            }
            return codePoint != '\n' && codePoint != '\r' && codePoint != '\t';
        }

        /** 글자 방향을 바꾸는 문자: 방향 끼워 넣기·덮어쓰기(U+202A~U+202E)와 방향 떼어 놓기(U+2066~U+2069). */
        private static boolean isDirectionControl(int codePoint) {
            return (codePoint >= 0x202A && codePoint <= 0x202E) || (codePoint >= 0x2066 && codePoint <= 0x2069);
        }
    }
}
