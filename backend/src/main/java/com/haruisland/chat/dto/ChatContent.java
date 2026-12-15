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
import java.util.Set;

/**
 * 전체 채팅 내용 규칙: 앞뒤 공백을 뺀 뒤 {@link ChatMessage#CONTENT_MAX_LENGTH}자 이하, 보이는 글자가 하나는 있어야 하고, 줄바꿈·탭 말고는 제어
 * 문자가 없고, 글자 방향을 바꾸는 문자가 없다 (specs/chat.md).
 *
 * <p>{@code @Size}는 받은 그대로를 UTF-16 단위로 세서, 저장할 때 빠지는 앞뒤 공백까지 세고 이모지는 2자로 센다. 여기서는 저장할 모양으로 바꾼 뒤
 * 글자(코드 포인트) 수로 센다. DB의 {@code VARCHAR(200)}이 세는 기준과 같다.
 *
 * <p>일정 제목과 달리 줄바꿈은 막지 않는다. 말풍선은 여러 줄로 보여도 된다. 나머지 제어 문자는 막는다 — 특히 NUL은 PostgreSQL이 저장하지
 * 못해 {@code INTERNAL_ERROR}로 끝나고 서버에 스택이 남으므로, 여기서 {@code INVALID_INPUT}으로 막는다
 * ({@code admin.dto.PlainText}와 같은 기준).
 *
 * <p>보이지 않는 글자(줄바꿈 없는 공백 U+00A0, 폭 없는 공백 U+200B, 한글 채움 문자 U+3164 등)로만 된 글은 받지 않는다.
 * {@code @NotBlank}도 {@link String#strip()}도 이 글자들을 공백으로 보지 않아, 막지 않으면 빈 말풍선이 그대로 저장된다. 보이는 글자 사이에 섞인
 * 것은 받는다. 가족 이모지처럼 폭 없는 문자(U+200D)로 이어 붙인 이모지가 있어서 한 글자도 안 받을 수는 없다.
 *
 * <p>글자 방향을 바꾸는 문자(U+202E 등)는 어디에 있든 받지 않는다. 뒤에 오는 글자를 거꾸로 그리게 해서 닉네임이나 시각까지 뒤집어 보이게 할 수
 * 있고, 금칙어를 거꾸로 적어 보내면 저장된 글에서는 찾지 못하는데 화면에는 바로 보인다.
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

        /** 글자(Lo)로 분류되지만 화면에 아무것도 그리지 않는 한글 채움 문자와 빈 점자 ({@code admin.dto.PlainText}와 같은 목록). */
        private static final Set<Integer> BLANK_LETTERS = Set.of(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800);

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            String content = ChatMessage.normalizeContent(value);
            if (content.isEmpty()) {
                // 빈 값과 공백만 있는 값은 @NotBlank가 "보낼 내용을 입력해 주세요"로 막는다. 여기서도 막으면 오류가 두 개 나간다.
                return true;
            }
            if (content.codePoints().allMatch(Validator::isInvisible)) {
                return false;
            }
            if (content.codePoints().anyMatch(Validator::isForbidden)) {
                return false;
            }
            return content.codePointCount(0, content.length()) <= ChatMessage.CONTENT_MAX_LENGTH;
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
