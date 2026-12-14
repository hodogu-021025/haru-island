package com.haruisland.world.service;

import com.haruisland.world.dto.IslandSnapshot;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpSubscription;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.stereotype.Component;

/**
 * 입장 스냅샷을 그 연결의 스냅샷 구독으로 브로커를 거치지 않고 바로 보낸다 (specs/world.md 섬 입장 스냅샷).
 *
 * <p>서버는 한 연결에서 받은 프레임을 여러 스레드가 나눠 처리한다. 그래서 프론트가 스냅샷 큐를 구독한 뒤 입장을 보내도, 브로커가 그 구독을 등록하기 전에
 * 입장이 먼저 처리되면 브로커로 보낸 스냅샷은 받을 구독이 없어 버려진다.
 *
 * <p>구독 기록({@link SimpUserRegistry})은 다르다. Spring은 연결에서 프레임을 하나씩 읽으며 구독 프레임을 처리 대기열에 넘긴 직후, 다음 프레임을
 * 읽기 전에 구독 이벤트를 내고, 구독 기록은 그 이벤트로 바로 남는다. 그래서 입장을 처리할 때 그 앞에 보낸 스냅샷 구독은 구독 기록에 반드시 있다. 거기서
 * 구독 id를 찾아 연결로 바로 보내면 버려지지 않는다 ({@code @SubscribeMapping}의 응답과 같은 방식).
 *
 * <p>브로커를 거치지 않으므로 브로커의 "보낸 순서 지키기"에서 빠진다. 스냅샷보다 먼저 도착한 {@code JOIN}·{@code LEAVE}·이동은 프론트가 모아
 * 두었다가 스냅샷 뒤에 적용하고, 늦게 도착한 옛 알림은 두 번 적용해도 결과가 같거나(JOIN·LEAVE) seq로 버려진다(이동).
 */
@Component
class SnapshotSender {

    /** 프론트가 구독하는 주소. 구독 기록에는 프론트가 보낸 주소 그대로 남는다. */
    static final String USER_SNAPSHOT_DESTINATION = "/user" + IslandEnterService.SNAPSHOT_QUEUE;

    private final SimpUserRegistry userRegistry;
    private final SimpMessagingTemplate toClient;
    private final SimpMessageSendingOperations messaging;

    SnapshotSender(
            SimpUserRegistry userRegistry,
            @Qualifier("clientOutboundChannel") MessageChannel clientOutboundChannel,
            @Qualifier("brokerMessageConverter") MessageConverter brokerMessageConverter,
            SimpMessageSendingOperations messaging) {
        this.userRegistry = userRegistry;
        this.toClient = new SimpMessagingTemplate(clientOutboundChannel);
        this.toClient.setMessageConverter(brokerMessageConverter);
        this.messaging = messaging;
    }

    /**
     * 그 연결의 스냅샷 구독마다 보낸다. 구독 기록에 없으면(스냅샷 큐를 구독하지 않고 입장만 보낸 경우) 예전처럼 브로커로 보낸다. 받을 구독이 없으면
     * 브로커가 버린다.
     */
    void send(Long userId, String sessionId, IslandSnapshot snapshot) {
        List<String> subscriptionIds = snapshotSubscriptions(userId, sessionId);
        if (subscriptionIds.isEmpty()) {
            messaging.convertAndSendToUser(String.valueOf(userId), IslandEnterService.SNAPSHOT_QUEUE, snapshot);
            return;
        }
        for (String subscriptionId : subscriptionIds) {
            SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
            accessor.setSessionId(sessionId);
            accessor.setSubscriptionId(subscriptionId);
            accessor.setLeaveMutable(true);
            toClient.convertAndSend(USER_SNAPSHOT_DESTINATION, snapshot, accessor.getMessageHeaders());
        }
    }

    private List<String> snapshotSubscriptions(Long userId, String sessionId) {
        SimpUser user = userRegistry.getUser(String.valueOf(userId));
        SimpSession session = user == null ? null : user.getSession(sessionId);
        if (session == null) {
            return List.of();
        }
        return session.getSubscriptions().stream()
                .filter(subscription -> USER_SNAPSHOT_DESTINATION.equals(subscription.getDestination()))
                .map(SimpSubscription::getId)
                .toList();
    }
}
