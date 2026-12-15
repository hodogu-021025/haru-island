package com.haruisland.world.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.haruisland.auth.AvatarLook;
import com.haruisland.world.IslandLeftEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.scheduling.TaskScheduler;

/**
 * 퇴장이 확정될 때만 {@link IslandLeftEvent}를 한 번 내는지 (specs/world.md "입장·퇴장과 좌표 정리"). 5초 퇴장 대기는 기다리지 않고, 스케줄러에
 * 걸린 일을 붙잡아 두었다가 직접 실행한다.
 */
class IslandLeftEventTest {

    private static final AvatarLook LOOK = new AvatarLook("character-robot", null);
    private static final Long USER = 7L;
    private static final Long HOME = 1L;
    private static final Long OTHER = 2L;

    private final List<Object> published = new ArrayList<>();
    private final List<Runnable> scheduled = new ArrayList<>();
    private IslandPresence presence;

    @BeforeEach
    void setUp() {
        TaskScheduler scheduler = mock(TaskScheduler.class);
        given(scheduler.getClock()).willReturn(Clock.systemUTC());
        given(scheduler.schedule(any(Runnable.class), any(Instant.class))).willAnswer(invocation -> {
            scheduled.add(invocation.getArgument(0));
            return mock(ScheduledFuture.class);
        });
        ApplicationEventPublisher events = published::add;
        presence = new IslandPresence(mock(SimpMessageSendingOperations.class), scheduler, events);
    }

    @Test
    @DisplayName("서버가 끊으면(leaveNow) 있던 섬으로 한 번 낸다")
    void publishesOnServerDisconnect() {
        presence.enter(USER, HOME, LOOK);

        presence.leaveNow(USER);
        presence.leaveNow(USER);

        assertThat(published).containsExactly(new IslandLeftEvent(USER, HOME));
    }

    @Test
    @DisplayName("섬에 들어가 있지 않으면 끊어도 내지 않는다")
    void nothingWhenNotInIsland() {
        presence.leaveNow(USER);

        assertThat(published).isEmpty();
    }

    @Test
    @DisplayName("연결이 끊기고 5초 대기가 끝나면 낸다")
    void publishesWhenLeaveWaitEnds() {
        presence.enter(USER, HOME, LOOK);
        presence.startLeaveTimer(USER);
        assertThat(published).isEmpty();

        scheduled.getFirst().run();

        assertThat(published).containsExactly(new IslandLeftEvent(USER, HOME));
    }

    @Test
    @DisplayName("5초 안에 다시 붙으면 대기가 끝나도 내지 않는다 (퇴장이 아님)")
    void nothingWhenReconnectedWithinWait() {
        presence.enter(USER, HOME, LOOK);
        presence.startLeaveTimer(USER);
        presence.cancelLeaveTimer(USER);
        presence.enter(USER, HOME, LOOK);

        scheduled.getFirst().run();

        assertThat(published).isEmpty();
    }

    @Test
    @DisplayName("다른 섬으로 옮기면 앞 섬으로 내고, 같은 섬에 다시 들어오면 내지 않는다")
    void publishesPreviousIslandOnSwitch() {
        presence.enter(USER, HOME, LOOK);
        presence.enter(USER, HOME, LOOK);
        assertThat(published).isEmpty();

        presence.enter(USER, OTHER, LOOK);

        assertThat(published).containsExactly(new IslandLeftEvent(USER, HOME));
    }
}
