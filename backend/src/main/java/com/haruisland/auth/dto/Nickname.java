package com.haruisland.auth.dto;

import com.haruisland.auth.domain.User;
import com.haruisland.chat.ChatFacade;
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
 * 닉네임 규칙: 앞뒤 공백 제거와 NFC 정규화를 한 뒤 2~12자, 완성형 한글(가~힣)·영문·숫자만, 금칙어가 들어 있지 않음.
 *
 * <p>이메일 가입, 구글 가입, 닉네임 중복 확인이 같은 규칙을 쓴다. 길이와 글자는 DB에도 같은 제약(ck_users_nickname_length,
 * ck_users_nickname_chars)이 있다. 비어 있는 값은 통과시키므로 필수 여부는 {@code @NotBlank}로 따로 건다 (한 입력칸에 에러 문구가 둘
 * 나오지 않게).
 *
 * <p>금칙어는 채팅처럼 가려서 보여 줄 수 없어 가입 때 거부한다 (specs/admin.md "금칙어"). 형식 오류와 같은 {@code 400 INVALID_INPUT}에
 * 닉네임 입력칸 오류로 답해서, 화면이 다른 형식 오류처럼 입력칸 아래에 보여 준다. 금칙어 목록은 채팅 기능이 메모리에 들고 있어 DB를 읽지 않는다.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = Nickname.Validator.class)
public @interface Nickname {

    String message() default "닉네임을 확인해 주세요";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<Nickname, String> {

        static final int MIN_LENGTH = 2;
        static final int MAX_LENGTH = 12;
        private static final Pattern ALLOWED = Pattern.compile("^[가-힣A-Za-z0-9]+$");

        private final ChatFacade chatFacade;

        /** Spring이 검사기를 만들 때 넣어 준다 (요청 본문 {@code @Valid}와 요청 파라미터 검사 모두 Spring의 검사기를 쓴다). */
        public Validator(ChatFacade chatFacade) {
            this.chatFacade = chatFacade;
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            String nickname = User.normalizeNickname(value);
            if (nickname.isEmpty()) {
                return true;
            }
            int length = nickname.codePointCount(0, nickname.length());
            if (length < MIN_LENGTH || length > MAX_LENGTH) {
                return reject(context, "닉네임은 2~12자여야 합니다");
            }
            if (!ALLOWED.matcher(nickname).matches()) {
                return reject(context, "닉네임은 한글, 영문, 숫자만 쓸 수 있습니다");
            }
            if (chatFacade.containsBannedWord(nickname)) {
                return reject(context, "닉네임에 쓸 수 없는 말이 들어 있습니다");
            }
            return true;
        }

        private static boolean reject(ConstraintValidatorContext context, String message) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
            return false;
        }
    }
}
