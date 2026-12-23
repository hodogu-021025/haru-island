package com.haruisland.auth.domain;

import com.haruisland.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

/**
 * 가입·로그인 기능의 에러 코드.
 *
 * <p>JWT 필터도 던지는 코드(ACCESS_TOKEN_*, ACCOUNT_SUSPENDED)는 common이 이 기능을 알 수 없어서
 * {@link com.haruisland.common.security.SecurityErrorCode}에 있다.
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum AuthErrorCode implements ErrorCode {
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 가입된 이메일입니다"),
    DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "이미 사용 중인 닉네임입니다"),

    /** 없는 이메일인지 틀린 비밀번호인지 구분하지 않는다. 구분하면 가입 여부를 알아내는 통로가 된다. */
    LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다"),
    /** Refresh Token 없음·만료·폐기, 로그아웃함, 다른 기기에서 새로 로그인함. 프론트는 다시 재발급하지 않고 로그인 화면으로 간다. */
    REFRESH_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요"),
    /** 이미 바뀐 예전 Refresh Token이 다시 쓰임 (탈취 의심). 로그인 기록을 지우고 실시간 연결도 끊는다. */
    REFRESH_TOKEN_REUSED(HttpStatus.UNAUTHORIZED, "보안을 위해 로그아웃되었습니다. 다시 로그인해 주세요"),
    /** 구글 가입 티켓이 없거나 만료됨 (닉네임 화면에서 10분 넘게 머무름 등). 프론트는 구글 로그인부터 다시 하게 한다. */
    OAUTH_SIGNUP_EXPIRED(HttpStatus.UNAUTHORIZED, "다시 구글로 로그인해 주세요"),
    /** 쿠키로 인증하는 API를 허용되지 않은 Origin에서 부름 (CSRF 막기). 정상 프론트에서는 생기지 않는다. */
    INVALID_ORIGIN(HttpStatus.FORBIDDEN, "허용되지 않은 요청입니다"),
    /** 뽑지 않은 캐릭터·펫으로 바꾸려 함. 화면은 잠가 두므로 다른 탭에서 바뀌었거나 직접 부른 경우다. */
    AVATAR_NOT_OWNED(HttpStatus.FORBIDDEN, "아직 갖지 않은 캐릭터나 펫이에요. 상점에서 뽑을 수 있어요"),
    /** 탈퇴한 회원을 정지·정지 해제하려 함 ({@code AuthFacade.suspend}·{@code unsuspend}). 관리자 화면이 사유를 보여 준다. */
    MEMBER_WITHDRAWN(HttpStatus.CONFLICT, "탈퇴한 회원입니다"),
    /** 탈퇴 본인 확인 실패: 비밀번호가 틀렸거나, 구글로만 가입한 회원의 구글 확인이 없다 (specs/auth.md "회원 탈퇴"). */
    REAUTH_FAILED(HttpStatus.BAD_REQUEST, "본인 확인에 실패했습니다"),
    /** 관리자 계정이 탈퇴하려 함. 관리자가 실수로 사라지지 않게, 권한을 먼저 회수해야 한다. */
    ADMIN_WITHDRAWAL_FORBIDDEN(HttpStatus.CONFLICT, "관리자 권한을 먼저 회수해야 합니다");

    private final HttpStatus status;
    private final String message;
}
