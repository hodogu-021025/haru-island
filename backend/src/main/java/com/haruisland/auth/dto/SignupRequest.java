package com.haruisland.auth.dto;

import com.haruisland.auth.domain.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 회원가입 요청.
 *
 * <p>이메일은 앞뒤 공백을, 닉네임은 앞뒤 공백과 유니코드 표현 차이를 여기서 먼저 정리한 뒤 검사한다. 비밀번호는 입력한 그대로 둔다.
 *
 * @param email 로그인 ID. 영문 문자(ASCII)만. 영어가 아닌 글자는 Java와 DB가 소문자로 바꾸는 결과가 다를 수 있어서 받지 않는다
 * @param password 8~20자, UTF-8 72바이트 이하
 * @param nickname 2~12자, 완성형 한글·영문·숫자
 */
public record SignupRequest(
        @NotBlank(message = "이메일을 입력해 주세요")
        @Size(max = 254, message = "이메일이 너무 깁니다")
        @Email(message = "이메일 형식이 올바르지 않습니다")
        @Pattern(regexp = EMAIL_CHARACTERS, message = "이메일은 영문, 숫자, 기호만 쓸 수 있습니다")
        String email,

        @NotBlank(message = "비밀번호를 입력해 주세요") @Password String password,
        @NotBlank(message = "닉네임을 입력해 주세요") @Nickname String nickname) {

    /** 이메일에 쓸 수 있는 글자: 공백과 제어 문자를 뺀 ASCII. 저장된 이메일은 모두 이 모양이다. */
    public static final String EMAIL_CHARACTERS = "^[\\x21-\\x7E]*$";

    public SignupRequest {
        email = email == null ? null : email.strip();
        nickname = nickname == null ? null : User.normalizeNickname(nickname);
    }

    /**
     * record 기본 toString은 모든 값을 그대로 보여 줘서, 실수로 로그에 찍혀도 남지 않게 비밀번호와 이메일(개인 정보)을 가린다. 공통 에러 처리기도
     * 같은 이유로 저장하려던 값을 로그에 남기지 않는다.
     */
    @Override
    public String toString() {
        return "SignupRequest[email=****, password=****, nickname=" + nickname + "]";
    }
}
