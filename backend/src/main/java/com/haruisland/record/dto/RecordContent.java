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
import java.util.regex.Pattern;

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

        /** \n·\r뿐 아니라 U+0085, U+2028, U+2029 같은 줄바꿈도 막는다. */
        private static final Pattern LINE_BREAK = Pattern.compile("\\R");

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            String content = DailyRecord.normalizeContent(value);
            if (content == null) {
                return true;
            }
            return !LINE_BREAK.matcher(content).find()
                    && content.codePointCount(0, content.length()) <= DailyRecord.CONTENT_MAX_LENGTH;
        }
    }
}
