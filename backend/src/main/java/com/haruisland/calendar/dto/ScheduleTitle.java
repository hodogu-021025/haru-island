package com.haruisland.calendar.dto;

import com.haruisland.calendar.domain.Schedule;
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
 * 일정 제목 규칙: 줄바꿈이 없고, 앞뒤 공백을 뺀 뒤 {@link Schedule#TITLE_MAX_LENGTH}자 이하.
 *
 * <p>줄바꿈은 {@code \n}·{@code \r}뿐 아니라 U+0085, U+2028, U+2029도 막는다 (하루 기록 한 줄과 같은 기준). 캘린더 칸과 AI 답변에 한 줄로
 * 보이는 값이기 때문이다.
 *
 * <p>{@code @Size}는 받은 그대로를 UTF-16 단위로 세서, 저장할 때 빠지는 앞뒤 공백까지 세고 이모지는 2자로 센다. 여기서는 저장할 모양으로 바꾼 뒤
 * 글자(코드 포인트) 수로 센다. DB의 {@code VARCHAR(50)}·{@code char_length}, AI 일정 초안이 제목을 자르는 기준과 같다. 비어 있는 값은
 * 통과시키므로 필수 여부는 {@code @NotBlankText}로 따로 건다.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ScheduleTitle.Validator.class)
public @interface ScheduleTitle {

    String message() default "일정 제목은 줄바꿈 없이 " + Schedule.TITLE_MAX_LENGTH + "자 이하여야 합니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ScheduleTitle, String> {

        private static final Pattern LINE_BREAK = Pattern.compile("\\R");

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            String title = Schedule.normalizeTitle(value);
            return !LINE_BREAK.matcher(title).find()
                    && title.codePointCount(0, title.length()) <= Schedule.TITLE_MAX_LENGTH;
        }
    }
}
