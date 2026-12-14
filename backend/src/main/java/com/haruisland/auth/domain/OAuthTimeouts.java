package com.haruisland.auth.domain;

import java.time.Duration;

/** 구글 로그인 동안 잠깐 쓰는 값의 수명. Redis에 둔 내용과 그 ID를 담은 쿠키가 같은 수명을 쓴다. */
public final class OAuthTimeouts {

    /** 인가 요청. 구글 로그인 화면에서 3분 넘게 머무르면 처음부터 다시 한다. */
    public static final Duration AUTH_REQUEST = Duration.ofMinutes(3);

    /** 구글 가입 티켓. 닉네임 화면에서 10분 넘게 머무르면 구글 로그인부터 다시 한다. */
    public static final Duration SIGNUP_TICKET = Duration.ofMinutes(10);

    private OAuthTimeouts() {}
}
