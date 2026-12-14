package com.haruisland.auth.dto;

import com.haruisland.auth.domain.User;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 로그인 요청.
 *
 * <p>비어 있는지와 최대 길이만 본다. 가입 규칙(이메일 형식, 비밀번호 8자 이상)은 걸지 않는다: 규칙에 맞지 않는 값은 어차피 맞는 계정이 없어서
 * {@code LOGIN_FAILED}가 되고, 여기서 400으로 따로 답하면 가입 규칙이 바뀔 때 예전 규칙의 비밀번호로는 로그인하지 못하게 된다.
 *
 * <p>길이 제한은 지나치게 큰 입력을 막는 용도라서, <b>가입할 수 있는 값은 하나도 걸리지 않게</b> 넉넉히 잡는다. {@code @Size}는 글자 수가
 * 아니라 UTF-16 단위를 세므로 가입 규칙(20자)을 그대로 쓰면 안 된다: 이모지는 한 글자가 2단위라, 가입은 되는데 로그인은 400인 비밀번호가
 * 생긴다. 가입한 비밀번호는 72바이트 이하이고, UTF-16 단위 수는 UTF-8 바이트 수를 넘지 않으므로 72로 둔다.
 *
 * @param email 가입할 때와 같은 방식으로 정리한다 (앞뒤 공백 제거, 소문자). 실패 횟수도 이 값으로 센다
 * @param password 입력한 그대로
 */
public record LoginRequest(
        @NotBlank(message = "이메일을 입력해 주세요") @Size(max = 254, message = "이메일이 너무 깁니다")
        String email,

        @NotBlank(message = "비밀번호를 입력해 주세요") @Size(max = Password.MAX_BYTES, message = "비밀번호가 너무 깁니다")
        String password) {

    public LoginRequest {
        email = email == null ? null : User.normalizeEmail(email);
    }

    /** 실수로 로그에 찍혀도 남지 않게 비밀번호와 이메일(개인 정보)을 가린다. */
    @Override
    public String toString() {
        return "LoginRequest[email=****, password=****]";
    }
}
