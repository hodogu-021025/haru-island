package com.haruisland.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.haruisland.media.client.LiveKitRoomClient;
import com.haruisland.world.WorldFacade;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.FixedDelayTask;

/**
 * 정리 작업이 설정대로 등록되는지 (specs/media.md "남은 사람 정리"). application.yml과 같은 모양의 값({@code 1m}, {@code 2m})을 스케줄러가 읽는지,
 * 켜지 않으면(기본) 빈 자체가 없는지 본다. 테스트 설정은 정리를 꺼 두므로 앱 전체를 띄우는 테스트로는 이것을 알 수 없다.
 */
class LiveKitRoomReconcilerScheduleTest {

    /** 조건({@code @ConditionalOnProperty})을 보도록 설정 클래스로 넣는다. withBean으로 직접 넣으면 조건을 보지 않는다. */
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Dependencies.class, ConditionalReconciler.class)
            .withPropertyValues("app.livekit.reconcile.interval=1m", "app.livekit.reconcile.start-delay=2m");

    @Test
    @DisplayName("켜져 있으면 1분 주기·2분 뒤 시작으로 등록된다")
    void registersWithDurations() {
        runner.withPropertyValues("app.livekit.reconcile.enabled=true").run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(LiveKitRoomReconciler.class);
            var tasks =
                    context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks();
            assertThat(tasks).singleElement().satisfies(scheduled -> {
                assertThat(scheduled.toString()).contains("LiveKitRoomReconciler.reconcile");
                assertThat(scheduled.getTask()).isInstanceOfSatisfying(FixedDelayTask.class, task -> {
                    assertThat(task.getIntervalDuration()).isEqualTo(Duration.ofMinutes(1));
                    assertThat(task.getInitialDelayDuration()).isEqualTo(Duration.ofMinutes(2));
                });
            });
        });
    }

    @Test
    @DisplayName("설정을 적지 않으면 꺼진다 (운영에서만 켬)")
    void absentWhenMissing() {
        runner.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(LiveKitRoomReconciler.class));
    }

    @Test
    @DisplayName("enabled=false면 정리 작업이 없다")
    void absentWhenDisabled() {
        runner.withPropertyValues("app.livekit.reconcile.enabled=false")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(LiveKitRoomReconciler.class));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    static class Dependencies {

        @Bean
        LiveKitTokenIssuer tokenIssuer() {
            return mock(LiveKitTokenIssuer.class);
        }

        @Bean
        LiveKitRoomClient roomClient() {
            return mock(LiveKitRoomClient.class);
        }

        @Bean
        WorldFacade worldFacade() {
            return mock(WorldFacade.class);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @Import(LiveKitRoomReconciler.class)
    static class ConditionalReconciler {}
}
