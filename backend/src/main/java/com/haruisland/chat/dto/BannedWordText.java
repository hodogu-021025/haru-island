package com.haruisland.chat.dto;

import com.haruisland.chat.domain.BannedWord;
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
 * 금칙어 규칙: 저장할 모양({@link BannedWord#normalize})으로 바꾼 뒤 1자 이상 {@link BannedWord#WORD_MAX_LENGTH}자 이하이고, 보이지
 * 않는 글자가 없다 (specs/admin.md "금칙어").
 *
 * <p>길이는 받은 그대로가 아니라 <b>저장할 모양으로 바꾼 뒤</b> 센다. 소문자로 바꾸면 길어지는 글자가 있어서(터키어 İ는 두 글자가 된다), 받은 값으로
 * 세면 50자를 통과한 말이 저장할 때 51자가 되어 DB에서 막힌다.
 *
 * <p>보이지 않는 글자(폭 없는 공백 U+200B, 줄바꿈 없는 공백 U+00A0, 글자 방향 바꾸기 U+202E 등)는 한 글자도 받지 않는다. 이런 글자만으로 된 말은
 * 목록에서 빈칸으로 보이고, 보통 말 사이에 끼어 있으면 사람이 치는 글과 영영 맞지 않아 가리지 못하는 금칙어가 된다. 낱말 사이의 보통 띄어쓰기는 받는다.
 *
 * <p>값이 없거나(null) 비어 있으면(공백만 있는 값 포함) 통과시킨다. 필수 여부는 {@code @NotBlank}로 따로 건다. 둘 다 막으면 같은 칸에 오류 문구가 두 개
 * 나간다. 그래서 이 검사는 꼭 {@code @NotBlank}와 함께 건다 ({@code ChatContent}와 같은 방식).
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = BannedWordText.Validator.class)
public @interface BannedWordText {

    String message() default "금칙어는 " + BannedWord.WORD_MAX_LENGTH + "자 이하여야 하고, 보이지 않는 문자는 쓸 수 없습니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<BannedWordText, String> {

        /** 글자로 분류되지만 화면에 아무것도 그리지 않는 한글 채움 문자와 빈 점자 ({@code admin.dto.PlainText}와 같은 목록). */
        private static final Set<Integer> BLANK_LETTERS = Set.of(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800);

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            String word = BannedWord.normalize(value);
            if (word.isEmpty()) {
                // 빈 값과 공백만 있는 값은 @NotBlank가 "금칙어를 입력해 주세요"로 막는다. 여기서도 막으면 오류가 두 개 나간다.
                return true;
            }
            if (word.codePoints().anyMatch(Validator::isInvisible)) {
                return false;
            }
            return word.codePointCount(0, word.length()) <= BannedWord.WORD_MAX_LENGTH;
        }

        /** 보통 띄어쓰기 한 칸만 빼고, 화면에 보이지 않는 글자는 모두 막는다. */
        private static boolean isInvisible(int codePoint) {
            if (codePoint == ' ') {
                return false;
            }
            return Character.isWhitespace(codePoint)
                    || Character.isSpaceChar(codePoint)
                    || Character.isISOControl(codePoint)
                    || Character.getType(codePoint) == Character.FORMAT
                    || BLANK_LETTERS.contains(codePoint);
        }
    }
}
