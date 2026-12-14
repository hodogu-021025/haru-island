package com.haruisland.common.security;

/**
 * 로그인 필터가 요청마다 읽는 Redis 키 (specs/auth.md). 이 키를 쓰는 기능(관리자 정지, 권한 회수, 탈퇴)도 여기서 이름을 만든다.
 */
public final class SecurityRedisKeys {

    /** 기한 없는 정지일 때 {@link #suspended}의 값. 시각이 아닌 값은 모두 기한 없는 정지로 본다. */
    public static final String PERMANENT_SUSPENSION = "permanent";

    private SecurityRedisKeys() {}

    /** 값: 정지 기한(UTC ISO-8601), 기한 없는 정지면 {@link #PERMANENT_SUSPENSION}. 있으면 그 회원의 요청을 403으로 막는다. */
    public static String suspended(long userId) {
        return "suspended:" + userId;
    }

    /** 값: epoch 초. 발급 시각이 이 값 이하인 Access Token을 401로 막는다 (강제 로그아웃). */
    public static String tokenRevokedBefore(long userId) {
        return "token-revoked-before:" + userId;
    }
}
