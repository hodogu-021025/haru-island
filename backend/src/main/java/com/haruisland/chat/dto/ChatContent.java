package com.haruisland.chat.dto;

import com.haruisland.chat.domain.ChatMessage;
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
 * 전체 채팅 내용 규칙: 앞뒤 공백을 뺀 뒤 {@link ChatMessage#CONTENT_MAX_LENGTH}자 이하, 줄바꿈·탭 말고는 제어 문자 없음
 * (specs/chat.md).
 *
 * <p>{@code @Size}는 받은 그대로를 UTF-16 단위로 세서, 저장할 때 빠지는 앞뒤 공백까지 세고 이모지는 2자로 센다. 여기서는 저장할 모양으로 바꾼 뒤
 * 글자(코드 포인트) 수로 센다. DB의 {@code VARCHAR(200)}이 세는 기준과 같다.
 *
 * <p>일정 제목과 달리 줄바꿈은 막지 않는다. 말풍선은 여러 줄로 보여도 된다. 나머지 제어 문자는 막는다 — 특히 NUL은 PostgreSQL이 저장하지
 * 못해 {@code INTERNAL_ERROR}로 끝나고 서버에 스택이 남으므로, 여기서 {@code INVALID_INPUT}으로 막는다
 * ({@code admin.dto.PlainText}와 같은 기준).
 *
 * <p>비어 있는 값은 통과시키므로 필수 여부는 {@code @NotBlank}로 따로 건다.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ChatContent.Validator.class)
public @interface ChatContent {

    String message() default "채팅 메시지는 " + ChatMessage.CONTENT_MAX_LENGTH + "자 이하여야 하고, 보이지 않는 문자는 쓸 수 없습니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ChatContent, String> {

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            String content = ChatMessage.normalizeContent(value);
            if (content.codePoints().anyMatch(Validator::isForbidden)) {
                return false;
            }
            return content.codePointCount(0, content.length()) <= ChatMessage.CONTENT_MAX_LENGTH;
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
