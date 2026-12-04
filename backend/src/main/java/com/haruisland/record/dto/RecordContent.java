package com.haruisland.record.dto;

import com.haruisland.record.domain.DailyRecord;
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
 * 하루 기록 한 줄 규칙: 줄바꿈이 없고, 앞뒤 공백을 뺀 뒤 {@link DailyRecord#CONTENT_MAX_LENGTH}자 이하 (이모지도 한 글자).
 *
 * <p>캘린더 일정 제목({@code ScheduleTitle})과 같은 기준으로 센다. 비어 있는 값은 통과한다 (한 줄은 없어도 된다).
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = RecordContent.Validator.class)
public @interface RecordContent {

    String message() default "한 줄 기록은 줄바꿈 없이 " + DailyRecord.CONTENT_MAX_LENGTH + "자 이하여야 합니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RecordContent, String> {

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            String content = DailyRecord.normalizeContent(value);
            if (content == null) {
                return true;
            }
            return content.indexOf('\n') < 0
                    && content.indexOf('\r') < 0
                    && content.codePointCount(0, content.length()) <= DailyRecord.CONTENT_MAX_LENGTH;
        }
    }
}
