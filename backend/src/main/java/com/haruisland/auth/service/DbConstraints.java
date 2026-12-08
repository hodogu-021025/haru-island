package com.haruisland.auth.service;

/** DB 제약 위반 예외에서 어느 제약에 걸렸는지 알아낸다. 가입이 확인과 저장 사이에 끼어든 다른 가입을 알맞은 응답으로 바꿀 때 쓴다. */
final class DbConstraints {

    /** 닉네임 중복 (대소문자 무시). 이메일 가입과 구글 가입이 함께 쓴다. */
    static final String USERS_NICKNAME = "uk_users_nickname";

    private DbConstraints() {}
}
