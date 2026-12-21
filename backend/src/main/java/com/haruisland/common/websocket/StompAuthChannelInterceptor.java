package com.haruisland.common.websocket;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
import com.haruisland.common.websocket.StompTokenVerifier.VerifiedToken;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/**
 * 클라이언트가 보낸 STOMP 프레임을 브로커와 핸들러에 넘기기 전에 확인한다 (specs/world.md의 연결 인증, specs/security.md).
 *
 * <ul>
 *   <li>연결(CONNECT·STOMP): Access Token을 확인하고, 통과하면 연결에 {@link StompPrincipal}을 붙인다. 브라우저 WebSocket은 첫 HTTP
 *       연결에 {@code Authorization} 헤더를 붙일 수 없어서, 토큰은 프레임의 {@code Authorization: Bearer {토큰}} 헤더로 받는다.
 *   <li>그 밖의 프레임(구독, 보내기 등): 연결 검사를 통과한 연결에서만 받는다. Spring은 연결하지 않은 채 보낸 프레임도 브로커에 넘기므로
 *       여기서 막는다.
 *   <li>구독·보내기(SUBSCRIBE·SEND): 토큰 만료 시각이 지났으면 연결을 {@code TOKEN_EXPIRED}(4001)로 닫고 그 프레임은 버린다.
 *   <li>구독(SUBSCRIBE): {@code /topic/...}과 {@code /user/queue/...} 주소만, 영문·숫자·{@code -}·{@code _} 칸을 {@code /} 하나로 이은 모양으로 받는다
 *       (패턴 문자 {@code * ? { }}, 빈 칸, 공백, {@code .}, {@code %} 불가). Spring
 *       기본 브로커는 구독 주소를 Ant 패턴으로 해석해서, 두면 {@code /topic/**}로 모든 섬을, {@code /queue/**}로 남의 개인 큐를 받을 수
 *       있다. 개인 큐는 {@code /user/queue/...}로 구독하면 Spring이 그 연결의 큐로 바꿔 준다. 그다음 기능이 등록한 {@link
 *       StompSubscriptionGuard}로 확인한다 (예: 섬 채널은 그 섬 멤버만).
 *   <li>구독 수: 한 연결이 동시에 가진 구독은 {@value #MAX_SUBSCRIPTIONS_PER_CONNECTION}개까지다. 넘으면 {@code TOO_MANY_REQUESTS}로
 *       끊는다. 브로커는 발행할 때마다 구독마다 한 번씩 보내므로, 두면 한 사람이 같은 섬 채널을 수천 번 구독해 섬의 걸음 하나하나를 수천 배로
 *       불릴 수 있다.
 *   <li>보내기(SEND): {@code /app/}으로만 받는다. {@code /topic}으로 직접 보내면 브로커가 구독자에게 그대로 전달해서, 보낸 사람을
 *       속인 메시지를 만들 수 있다. 구독자에게 가는 메시지는 서버 코드만 발행한다.
 *   <li>서버만 보내는 프레임(MESSAGE·RECEIPT·ERROR·CONNECTED): 클라이언트가 보내면 막는다. Spring은 클라이언트가 보낸 MESSAGE를
 *       SEND와 같은 종류로 다뤄서, 두면 {@code /topic}으로 보낸 MESSAGE 프레임이 SEND 검사를 피해 구독자에게 그대로 전달된다.
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    static final String AUTHORIZATION = "Authorization";
    private static final String BEARER = "Bearer ";
    private static final String APP_PREFIX = WebSocketConfig.APP_PREFIX + "/";

    /**
     * 클라이언트가 구독할 수 있는 주소. {@code /topic/...} 또는 {@code /user/queue/...}이고, 영문·숫자·{@code -}·{@code _}로 된 칸을 {@code /}
     * 하나로 이은 모양만 받는다.
     *
     * <ul>
     *   <li>{@code /queue/...} 직접 구독은 남의 개인 큐를 받는 길이라 막는다.
     *   <li>{@code *}·{@code ?}·{@code {}}는 브로커가 Ant 패턴으로 해석해 {@code /topic/**}처럼 여러 주소를 한꺼번에 받게 되므로 막는다.
     *   <li>빈 칸({@code //}, 끝의 {@code /}), 공백, {@code .}·{@code %}는 섬 채널 확인({@link StompSubscriptionGuard})이 주소를 기능과 다르게
     *       읽을 여지를 남기므로 막는다. 정상 프론트는 이런 주소를 쓰지 않는다.
     * </ul>
     */
    private static final Pattern SUBSCRIBABLE = Pattern.compile("^/(topic|user/queue)(/[A-Za-z0-9_-]+)+$");

    /**
     * 한 연결이 동시에 가질 수 있는 구독 수. 정상 섬 화면은 10개를 쓰고 캘린더 창을 열면 12개다 (섬 동기화 4, 알림 2, 채팅 4, 캘린더 2). 기능이 늘어도 걸리지
     * 않게 넉넉히 둔다.
     */
    static final int MAX_SUBSCRIPTIONS_PER_CONNECTION = 30;

    /** 서버가 클라이언트에게만 보내는 프레임. 클라이언트에게서 오면 받지 않는다. */
    private static final Set<StompCommand> SERVER_ONLY_COMMANDS =
            EnumSet.of(StompCommand.MESSAGE, StompCommand.RECEIPT, StompCommand.ERROR, StompCommand.CONNECTED);

    private final StompTokenVerifier verifier;
    private final WebSocketSessions sessions;
    private final AppTime appTime;
    private final List<StompSubscriptionGuard> subscriptionGuards;

    /**
     * 연결(sessionId)마다 지금 가진 구독 id. 같은 id로 다시 구독하면 브로커가 앞 구독을 바꾸므로 하나로 센다. 연결이 끝나면(DISCONNECT) 지운다.
     *
     * <p>한 연결의 프레임은 차례로 들어오고 preSend는 그 프레임을 받은 스레드에서 돌므로, 같은 연결의 세기가 겹치지 않는다.
     */
    private final Map<String, Set<String>> subscriptionIds = new ConcurrentHashMap<>();

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        // heartbeat는 명령이 없다.
        StompCommand command = accessor == null ? null : accessor.getCommand();
        if (command == null) {
            return message;
        }
        // DISCONNECT는 연결이 끊길 때 Spring이 스스로 만들기도 하므로 그대로 넘기고, 그 연결의 구독 수만 지운다.
        if (command == StompCommand.DISCONNECT) {
            forgetConnection(accessor.getSessionId());
            return message;
        }
        // STOMP 1.1부터 CONNECT 대신 STOMP 프레임으로도 연결한다. Spring은 둘을 똑같이 받아 주므로 둘 다 확인한다.
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            String token = bearerToken(accessor.getFirstNativeHeader(AUTHORIZATION));
            VerifiedToken verified = verifier.verify(token);
            accessor.setUser(new StompPrincipal(verified.user(), verified.expiresAt()));
            return message;
        }
        if (!(accessor.getUser() instanceof StompPrincipal principal)) {
            throw new StompConnectRejectedException(WsCloseReason.TOKEN_INVALID);
        }
        if (SERVER_ONLY_COMMANDS.contains(command)) {
            throw new BusinessException(CommonErrorCode.ACCESS_DENIED);
        }
        if ((command == StompCommand.SEND || command == StompCommand.SUBSCRIBE) && expired(accessor, principal)) {
            return null;
        }
        if (command == StompCommand.SEND && !isAppDestination(accessor.getDestination())) {
            throw new BusinessException(CommonErrorCode.ACCESS_DENIED);
        }
        if (command == StompCommand.SUBSCRIBE) {
            String destination = accessor.getDestination();
            if (!isSubscribableDestination(destination)) {
                throw new BusinessException(CommonErrorCode.ACCESS_DENIED);
            }
            // 기능의 확인(섬 멤버 조회 등)보다 먼저 센다: 넘친 구독으로 DB를 읽지 않게.
            Set<String> held = heldSubscriptions(accessor.getSessionId());
            String subscriptionId = accessor.getSubscriptionId();
            if (held != null
                    && subscriptionId != null
                    && !held.contains(subscriptionId)
                    && held.size() >= MAX_SUBSCRIPTIONS_PER_CONNECTION) {
                throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
            }
            subscriptionGuards.forEach(guard -> guard.check(principal.user(), destination));
            // id 없는 구독은 브로커도 등록하지 않으므로 세지 않는다.
            if (held != null && subscriptionId != null) {
                held.add(subscriptionId);
            }
        }
        if (command == StompCommand.UNSUBSCRIBE) {
            Set<String> held = heldSubscriptions(accessor.getSessionId());
            if (held != null && accessor.getSubscriptionId() != null) {
                held.remove(accessor.getSubscriptionId());
            }
        }
        return message;
    }

    /** 그 연결의 구독 id 모음. 연결 id가 없으면 null (세지 않음). */
    private Set<String> heldSubscriptions(String sessionId) {
        return sessionId == null
                ? null
                : subscriptionIds.computeIfAbsent(sessionId, id -> ConcurrentHashMap.newKeySet());
    }

    private void forgetConnection(String sessionId) {
        if (sessionId != null) {
            subscriptionIds.remove(sessionId);
        }
    }

    /** 그 연결의 구독 수를 세고 있는지. 끊긴 연결을 잊는지 테스트가 확인한다. */
    boolean tracks(String sessionId) {
        return subscriptionIds.containsKey(sessionId);
    }

    /**
     * 만료됐으면 연결을 닫는다. 가만히 있는 연결은 world 기능이 1분마다 따로 확인한다.
     *
     * <p>프론트는 4001을 받으면 재발급한 뒤 다시 연결한다.
     */
    private boolean expired(StompHeaderAccessor accessor, StompPrincipal principal) {
        if (appTime.now().isBefore(principal.expiresAt())) {
            return false;
        }
        sessions.close(accessor.getSessionId(), WsCloseReason.TOKEN_EXPIRED);
        return true;
    }

    /** 패턴 문자가 없고, 구독할 수 있는 곳으로 시작하는 주소인지. */
    private static boolean isSubscribableDestination(String destination) {
        return destination != null && SUBSCRIBABLE.matcher(destination).matches();
    }

    private static boolean isAppDestination(String destination) {
        return destination != null && destination.startsWith(APP_PREFIX);
    }

    /** REST(JwtAuthenticationFilter)와 같이 {@code Bearer}의 대소문자는 가리지 않고, 토큰 앞뒤 공백은 뺀다 (RFC 6750). */
    private static String bearerToken(String header) {
        if (header == null
                || header.length() <= BEARER.length()
                || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            throw new StompConnectRejectedException(WsCloseReason.TOKEN_INVALID);
        }
        // REST와 같이 앞뒤 공백을 뺀다. 빼지 않으면 같은 토큰이 REST에서는 통하고 STOMP에서는 TOKEN_INVALID가 된다.
        String token = header.substring(BEARER.length()).strip();
        if (token.isEmpty()) {
            throw new StompConnectRejectedException(WsCloseReason.TOKEN_INVALID);
        }
        return token;
    }
}
