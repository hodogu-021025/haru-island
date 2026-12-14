package com.haruisland.common.websocket;

import com.haruisland.common.security.AuthUser;
import java.security.Principal;
import java.time.Instant;

/**
 * STOMP 연결의 주인. CONNECT 검사를 통과하면 연결에 붙는다.
 *
 * <p>이름이 userId라서 {@code convertAndSendToUser(userId, "/queue/...")}로 그 사람에게만 보낼 수 있다. 메시지를 보낸 사람은 항상 여기서
 * 꺼내고, 메시지 본문의 userId는 믿지 않는다.
 *
 * @param user 연결한 사용자
 * @param expiresAt Access Token 만료 시각
 */
public record StompPrincipal(AuthUser user, Instant expiresAt) implements Principal {

    @Override
    public String getName() {
        return String.valueOf(user.userId());
    }
}
