package com.haruisland.auth.dto;

import jakarta.validation.constraints.Size;

/**
 * 회원 탈퇴 요청.
 *
 * @param password 본인 확인용 비밀번호. 비어 있거나 틀리면 {@code 400 REAUTH_FAILED}. 구글로만 가입한 회원은 비밀번호가 없어서 보내지 않는다
 */
public record WithdrawalRequest(
        @Size(max = Password.MAX_BYTES, message = "비밀번호가 너무 깁니다")
        String password) {

    /** 실수로 로그에 찍혀도 남지 않게 비밀번호를 가린다. */
    @Override
    public String toString() {
        return "WithdrawalRequest[password=****]";
    }
}
