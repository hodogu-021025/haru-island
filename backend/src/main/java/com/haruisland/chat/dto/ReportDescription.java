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

/**
 * 신고 설명 규칙: 앞뒤 공백을 뺀 뒤 {@link Report#DESCRIPTION_MAX_LENGTH}자 이하, 줄바꿈·탭 말고는 제어 문자 없음.
 *
 * <p>{@link ChatContent}와 같은 기준이고 길이만 다르다. {@code admin.dto.PlainText}가 이 일을 더 잘 하지만 다른 기능의 하위
 * 패키지라 쓸 수 없다 (ArchitectureRulesTest).
 *
 * <p>설명은 선택이라 비어 있어도 통과한다. 빈 값은 엔티티가 null로 바꿔 저장한다.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ReportDescription.Validator.class)
public @interface ReportDescription {

    String message() default "신고 설명은 " + Report.DESCRIPTION_MAX_LENGTH + "자 이하여야 하고, 보이지 않는 문자는 쓸 수 없습니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ReportDescription, String> {

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            String description = value.strip();
            if (description.codePoints().anyMatch(Validator::isForbidden)) {
                return false;
            }
            return description.codePointCount(0, description.length()) <= Report.DESCRIPTION_MAX_LENGTH;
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
