package com.haruisland.auth.dto;

import com.haruisland.auth.domain.User;
import jakarta.validation.constraints.NotBlank;

/**
 * 구글 가입 요청. 구글 계정은 {@code oauth_signup} 쿠키의 티켓으로 알아내고, 여기서는 닉네임만 받는다.
 *
 * @param nickname 2~12자, 완성형 한글·영문·숫자 (이메일 가입과 같은 규칙)
 */
public record OAuthSignupRequest(
        @NotBlank(message = "닉네임을 입력해 주세요") @Nickname String nickname) {

    public OAuthSignupRequest {
        nickname = nickname == null ? null : User.normalizeNickname(nickname);
    }
}
