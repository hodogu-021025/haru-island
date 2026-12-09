package com.haruisland.auth.domain;

import java.util.Objects;

/**
 * 구글이 확인해 준 사용자.
 *
 * @param sub 구글의 사용자 고유 ID. 바뀌지 않아서 이것으로 회원을 찾는다
 * @param email 구글 계정 이메일. 화면 표시용이고 계정 찾기에 쓰지 않는다. 구글이 주지 않으면 null
 */
public record GoogleIdentity(String sub, String email) {

    public GoogleIdentity {
        Objects.requireNonNull(sub, "sub");
    }

    /** 실수로 로그에 찍혀도 이메일(개인 정보)이 남지 않게 가린다. */
    @Override
    public String toString() {
        return "GoogleIdentity[sub=" + sub + ", email=****]";
    }
}
