package com.haruisland.media.service;

import com.haruisland.media.client.LiveKitRoomClient;
import com.haruisland.world.IslandLeftEvent;
import com.haruisland.world.WorldFacade;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

/**
 * 섬에서 퇴장이 확정되면 그 섬의 LiveKit 방에서도 내보낸다 (specs/media.md "토큰 발급"). 웹소켓만 닫으면 이미 받은 토큰으로 붙은 음성 연결이
 * 남아, 정지되거나 내보내진 사람이 계속 듣고 말할 수 있다.
 *
 * <p>퇴장 이벤트는 접속자 목록의 잠금 안에서 온다. 그 자리에서 LiveKit 응답을 기다리면 모든 섬의 입장·이동이 멈추므로, 이 기능의 스레드에 넘기기만
 * 하고 돌아온다.
 *
 * <p>스레드는 스프링 빈으로 등록하지 않고 여기서 직접 만든다. {@code Executor} 빈을 하나라도 등록하면 스프링 부트가 기본
 * {@code applicationTaskExecutor}를 만들지 않아 다른 기능에 영향이 간다. 친구끼리 쓰는 섬이라 퇴장이 몰릴 일이 적어 작게 두고, 대기가 가득
 * 차면(LiveKit이 오래 응답하지 않음) 버리고 WARN 로그를 남긴다. 버려도 그 사람은 섬에서는 이미 나갔고 LiveKit 방에만 남는다.
 */
@Slf4j
@Component
public class IslandLeftListener {

    private final LiveKitTokenIssuer tokenIssuer;
    private final LiveKitRoomClient roomClient;
    private final WorldFacade worldFacade;
    private final Executor executor;

    /** 직접 만든 스레드. 서버를 내릴 때 닫는다. 테스트가 넣은 실행기면 null. */
    private final ThreadPoolTaskExecutor ownedExecutor;

    @Autowired
    public IslandLeftListener(LiveKitTokenIssuer tokenIssuer, LiveKitRoomClient roomClient, WorldFacade worldFacade) {
        this(tokenIssuer, roomClient, worldFacade, newExecutor());
    }

    IslandLeftListener(
            LiveKitTokenIssuer tokenIssuer, LiveKitRoomClient roomClient, WorldFacade worldFacade, Executor executor) {
        this.tokenIssuer = tokenIssuer;
        this.roomClient = roomClient;
        this.worldFacade = worldFacade;
        this.executor = executor;
        this.ownedExecutor = executor instanceof ThreadPoolTaskExecutor pool ? pool : null;
    }

    private static ThreadPoolTaskExecutor newExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("livekit-remove-");
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(100);
        executor.setRejectedExecutionHandler((task, pool) -> log.warn("LiveKit 내보내기 대기가 가득 차서 하나를 버렸습니다"));
        // 서버를 내릴 때 남은 요청을 조금 기다린다 (응답 대기 5초보다 길게).
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        executor.initialize();
        return executor;
    }

    /** 잠금 안에서 불린다. 설정이 없으면 아무것도 하지 않고, 있으면 다른 스레드에 넘기기만 한다. */
    @EventListener
    public void onIslandLeft(IslandLeftEvent event) {
        if (!tokenIssuer.isReady()) {
            return;
        }
        executor.execute(() -> remove(event.userId(), event.islandId()));
    }

    /**
     * 보내기 직전에 그 사람이 그 섬에 다시 들어와 있으면 보내지 않는다. 나갔다 바로 다시 들어와 새 토큰으로 음성에 붙었는데, 늦게 도착한 내보내기가 새
     * 연결을 끊는 것을 막는다. 확인과 요청 사이의 아주 짧은 틈은 남는다.
     */
    private void remove(Long userId, Long islandId) {
        if (worldFacade.isIn(userId, islandId)) {
            return;
        }
        roomClient.removeParticipant(MediaTokenService.islandRoom(islandId), userId);
    }

    @PreDestroy
    void shutdown() {
        if (ownedExecutor != null) {
            ownedExecutor.shutdown();
        }
    }
}
