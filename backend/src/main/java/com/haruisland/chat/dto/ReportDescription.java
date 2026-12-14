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
 * 신고 설명 규칙: 앞뒤 공백을 뺀 뒤 {@link Report#DESCRIPTION_MAX_LENGTH}자 이하, 줄바꿈·탭 말고는 제어 문자 없음.
 *
 * <p>{@link ChatContent}와 같은 기준이고 길이만 다르다. {@code admin.dto.PlainText}가 이 일을 더 잘 하지만 다른 기능의 하위
 * 패키지라 쓸 수 없다 (ArchitectureRulesTest).
 *
 * <p>신고 설명은 선택이라 비어 있어도 통과한다. 빈 값은 엔티티가 null로 바꿔 저장한다. 관리자가 신고를 처리하며 쓰는 사유처럼
 * 꼭 있어야 하는 글은 {@link #required()}를 켠다.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ReportDescription.Validator.class)
public @interface ReportDescription {

    /**
     * 꼭 있어야 하는 글이면 true: null, 빈 글, 보이는 글자가 하나도 없는 글을 막는다.
     *
     * <p>보이지 않는 글자(전각 공백 U+3000, 줄바꿈 없는 공백 U+00A0, 폭 없는 공백 U+200B 등)로만 된 글도 막는다.
     * {@code @NotBlank}는 이 글자들을 공백으로 보지 않아 통과시키는데, 그러면 저장할 때 빈 글이 되어 DB 제약에 걸리거나
     * 사용자에게 빈 사유가 보인다 ({@code admin.dto.PlainText}와 같은 기준).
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
            if (required && description.codePoints().allMatch(Validator::isInvisible)) {
                return false;
            }
            if (description.codePoints().anyMatch(Validator::isForbidden)) {
                return false;
            }
            return description.codePointCount(0, description.length()) <= Report.DESCRIPTION_MAX_LENGTH;
        }

        /** 공백·서식 문자(Cf)·채움 문자처럼 보이는 것이 없는 글자. 빈 문자열이면 {@code allMatch}가 참이라 함께 막힌다. */
        private static boolean isInvisible(int codePoint) {
            return Character.isWhitespace(codePoint)
                    || Character.isSpaceChar(codePoint)
                    || Character.getType(codePoint) == Character.FORMAT
                    || BLANK_LETTERS.contains(codePoint);
        }

        /** 줄바꿈·탭은 받고 나머지 제어 문자(NUL, 백스페이스, ESC 등)는 막는다. */
        private static boolean isForbidden(int codePoint) {
            if (!Character.isISOControl(codePoint)) {
                return false;
            }
            return codePoint != '\n' && codePoint != '\r' && codePoint != '\t';
        }
    }
}
