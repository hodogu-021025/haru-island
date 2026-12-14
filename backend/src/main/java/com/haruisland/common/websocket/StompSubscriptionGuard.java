package com.haruisland.common.websocket;

import com.haruisland.common.security.AuthUser;

/**
 * 구독(SUBSCRIBE)해도 되는 주소인지 확인한다.
 *
 * <p>common은 기능 패키지를 모르므로, 섬 채널처럼 기능의 규칙이 필요한 확인은 그 기능이 이 인터페이스를 구현해 빈으로 등록한다.
 * {@link StompAuthChannelInterceptor}가 구독마다 등록된 확인을 모두 부른다.
 *
 * <p>거부할 때는 {@code BusinessException}을 던진다. ERROR 프레임의 {@code message} 헤더에 그 코드가 담기고 연결이 닫힌다. 정상
 * 프론트에서는 생기지 않는 위반에만 쓴다 (specs/errors.md의 STOMP에서 에러를 보내는 방법).
 */
public interface StompSubscriptionGuard {

    /**
     * @param user 구독하는 사람
     * @param destination 구독하려는 주소 (예: {@code /topic/island/3/move})
     */
    void check(AuthUser user, String destination);
}
