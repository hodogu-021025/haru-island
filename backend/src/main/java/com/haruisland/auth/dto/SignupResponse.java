package com.haruisland.auth.dto;

import com.haruisland.auth.domain.User;

/** 회원가입 응답. 토큰은 주지 않으므로 프론트는 이어서 로그인 API를 부른다. */
public record SignupResponse(Long id, String nickname) {

    public static SignupResponse from(User user) {
        return new SignupResponse(user.getId(), user.getNickname());
    }
}
