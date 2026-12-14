package com.haruisland.common.websocket;

import com.haruisland.common.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.Ordered;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/**
 * WebSocket(STOMP) 설정. 실시간 동기화·채팅·알림이 함께 쓴다.
 *
 * <ul>
 *   <li>{@code /app/...}: 클라이언트 → 서버 (예: {@code /app/island/{islandId}/move})
 *   <li>{@code /topic/...}: 서버 → 구독한 사람 모두 (예: {@code /topic/island/{islandId}/presence})
 *   <li>{@code /user/queue/...}: 서버 → 그 사용자에게만 (예: {@code /user/queue/notifications})
 * </ul>
 *
 * <p>로그인 확인은 HTTP 연결(handshake)이 아니라 CONNECT 프레임에서 한다 ({@link StompAuthChannelInterceptor}). 그래서
 * SecurityConfig는 {@code /ws/**}를 열어 둔다.
 *
 * <p><b>보내는 순서</b>: Spring은 기본으로 한 연결로 보낼 메시지를 여러 스레드가 나눠 보내서, 같은 사람의 LEAVE·JOIN이 발행한 순서와 다르게 도착해
 * 아바타가 사라질 수 있다 (specs/world.md "받은 순서대로 적용"). 그래서 보내는 쪽은 연결마다 발행한 순서를 지키게 한다.
 *
 * <p>받는 쪽 순서 보장({@code setPreserveReceiveOrder})은 켜지 않는다. 켜면 인터셉터에서 던진 예외가 다른 스레드에서 나서, CONNECT 거부·구독
 * 거부 때 사유 코드를 담은 ERROR 프레임이 클라이언트에 가지 않는다(StompConnectTest가 깨짐). 그래서 프론트는 "구독 → 입장"을 연달아 보내도 되지만,
 * 스냅샷을 일정 시간 안에 받지 못하면 입장을 한 번 더 보낸다 (입장은 여러 번 보내도 결과가 같음).
 */
@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    /** 서버와 클라이언트가 10초마다 신호를 주고받는다. 탭이 강제 종료돼 DISCONNECT가 오지 않아도 서버가 죽은 연결을 알아챈다. */
    static final long HEARTBEAT_MS = 10_000;

    /** 클라이언트가 서버 핸들러(@MessageMapping)로 보낼 때 쓰는 앞부분. 클라이언트는 여기로만 보낼 수 있다. */
    static final String APP_PREFIX = "/app";

    private final AppProperties appProperties;
    private final StompAuthChannelInterceptor authInterceptor;
    private final StompErrorHandler errorHandler;
    private final WebSocketSessions sessions;

    private TaskScheduler heartbeatScheduler;

    /** Spring이 STOMP용으로 만들어 두는 스케줄러를 heartbeat에 쓴다. 이 설정이 그 스케줄러보다 먼저 만들어지므로 늦게 주입받는다. */
    @Autowired
    public void setHeartbeatScheduler(
            @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler messageBrokerTaskScheduler) {
        this.heartbeatScheduler = messageBrokerTaskScheduler;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // 다른 사이트의 페이지가 사용자 브라우저로 우리 서버에 연결하지 못하게, CORS와 같은 허용 Origin만 받는다.
        registry.addEndpoint("/ws")
                .setAllowedOrigins(appProperties.allowedOrigins().toArray(String[]::new));
        registry.setErrorHandler(errorHandler);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.setApplicationDestinationPrefixes(APP_PREFIX);
        registry.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(new long[] {HEARTBEAT_MS, HEARTBEAT_MS})
                .setTaskScheduler(heartbeatScheduler);
        // 같은 연결로 보내는 메시지(JOIN·LEAVE 등)도 보낸 순서대로 나간다.
        registry.setPreservePublishOrder(true);
        registry.setUserDestinationPrefix("/user");
        // 한 연결로 보내는 메시지를 발행한 순서대로 보낸다 (같은 사람의 LEAVE → JOIN이 거꾸로 도착하지 않게).
        registry.setPreservePublishOrder(true);
        // 구독 기록(SimpUserRegistry)을 구독 이벤트의 다른 리스너보다 먼저 남긴다. 기본값은 순서가 정해지지 않아서, 구독 직후 멤버를 다시
        // 확인하는 world의 IslandSubscribeRecheck가 먼저 돌면 그 사이 커밋된 내보내기가 아직 기록되지 않은 구독을 못 보고 넘어간다.
        registry.setUserRegistryOrder(Ordered.HIGHEST_PRECEDENCE);
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(authInterceptor);
    }

    /** 서버가 연결을 사유 코드로 닫을 수 있게 열린 연결을 기억한다. */
    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.addDecoratorFactory(sessions);
    }
}
