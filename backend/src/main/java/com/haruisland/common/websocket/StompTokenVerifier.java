package com.haruisland.common.websocket;

import com.haruisland.common.security.AuthUser;
import java.time.Instant;

/**
 * STOMP CONNECT 때 Access Token을 확인한다.
 *
 * <p>실제 JWT 확인은 로그인 기능(auth)이 이 인터페이스를 구현해 빈으로 등록한다. 등록되기 전에는 모든 CONNECT가 {@code TOKEN_INVALID}로
 * 거부된다 ({@link StompAuthChannelInterceptor}). 테스트에서는 {@code @MockitoBean}으로 바꿔 쓴다.
 */
public interface StompTokenVerifier {

    /**
     * 통과하면 누구인지와 토큰 만료 시각을 돌려준다.
     *
     * <p>거부할 때는 {@link StompConnectRejectedException}을 사유와 함께 던진다: 만료·예전 로그인의 토큰(familyId 불일치)은
     * {@code TOKEN_EXPIRED}, 위조·형식 오류는 {@code TOKEN_INVALID}, 정지된 계정은 {@code ACCOUNT_SUSPENDED}
     * (specs/world.md의 연결 인증).
     *
     * @param accessToken {@code Bearer } 접두어를 뗀 토큰
     */
    VerifiedToken verify(String accessToken);

    /**
     * @param user 연결한 사용자
     * @param expiresAt 토큰 만료 시각. 연결 중 만료되면 서버가 연결을 끊는 데 쓴다
     */
    record VerifiedToken(AuthUser user, Instant expiresAt) {}
}
