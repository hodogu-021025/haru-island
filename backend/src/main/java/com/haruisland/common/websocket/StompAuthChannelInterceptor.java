package com.haruisland.common.websocket;

import com.haruisland.common.websocket.StompTokenVerifier.VerifiedToken;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/**
 * STOMP CONNECT 때 Access Token을 확인하고, 통과하면 연결에 {@link StompPrincipal}을 붙인다.
 *
 * <p>브라우저 WebSocket은 첫 HTTP 연결에 {@code Authorization} 헤더를 붙일 수 없어서, 토큰은 CONNECT 프레임의
 * {@code Authorization: Bearer {토큰}} 헤더로 받는다 (specs/world.md).
 */
@Component
@RequiredArgsConstructor
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    static final String AUTHORIZATION = "Authorization";
    private static final String BEARER = "Bearer ";

    /** 로그인 기능이 검증기를 등록하기 전에는 모든 연결을 거부한다 (지금 REST가 모두 401인 것과 같다). */
    private static final StompTokenVerifier REJECT_ALL = token -> {
        throw new StompConnectRejectedException(WsCloseReason.TOKEN_INVALID);
    };

    private final ObjectProvider<StompTokenVerifier> verifier;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() != StompCommand.CONNECT) {
            return message;
        }
        String token = bearerToken(accessor.getFirstNativeHeader(AUTHORIZATION));
        VerifiedToken verified = verifier.getIfAvailable(() -> REJECT_ALL).verify(token);
        accessor.setUser(new StompPrincipal(verified.user(), verified.expiresAt()));
        return message;
    }

    private static String bearerToken(String header) {
        if (header == null || !header.startsWith(BEARER) || header.length() == BEARER.length()) {
            throw new StompConnectRejectedException(WsCloseReason.TOKEN_INVALID);
        }
        return header.substring(BEARER.length());
    }
}
