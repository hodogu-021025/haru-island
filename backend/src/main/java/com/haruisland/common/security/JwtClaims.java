package com.haruisland.common.security;

/**
 * 토큰에 넣는 클레임 이름과 값. 발급(auth)과 검증(common)이 같은 이름을 쓰도록 한 곳에 둔다.
 *
 * <p>회원 번호는 표준 클레임 {@code sub}, Refresh Token의 번호는 표준 클레임 {@code jti}에 넣는다.
 */
public final class JwtClaims {

    public static final String ROLE = "role";

    /** 로그인 한 번에 하나 생기는 ID. 재발급해도 유지되고, 새로 로그인하면 바뀐다. */
    public static final String FAMILY_ID = "familyId";

    /** Access Token과 Refresh Token은 같은 키로 서명하므로, 이 값으로 구분해 서로 대신 쓰이지 못하게 한다. */
    public static final String TYPE = "type";

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private JwtClaims() {}
}
