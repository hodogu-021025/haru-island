package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.dto.AvatarRequest;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.auth.service.MeService;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.TestUsers;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 아바타를 바꾸면 커밋 뒤에 {@link AvatarChangedEvent}가 나간다. 받는 쪽(world)과 같은 방식(AFTER_COMMIT 리스너)으로 받아 확인한다.
 *
 * <p>테스트 전용 리스너를 붙여서 다른 통합 테스트와 앱을 따로 띄운다 ({@code SignupRollbackTest}와 같은 방식).
 */
@IntegrationTest
class AvatarChangedEventTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    private final List<Long> userIds = new ArrayList<>();

    @Autowired
    MeService meService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    Recorder recorder;

    @Autowired
    StringRedisTemplate redisTemplate;

    @AfterEach
    void deleteUsers() {
        TestUsers.delete(jdbcTemplate, redisTemplate, userIds);
    }

    @BeforeEach
    void clear() {
        recorder.events.clear();
    }

    @Test
    @DisplayName("바꾸면 커밋된 뒤 바뀐 값으로 이벤트가 한 번 나간다")
    void publishesAfterCommit() {
        long userId = newUser();
        own(userId, "character-knight", "animal-fox");

        meService.changeAvatar(userId, new AvatarRequest("character-knight", "animal-fox"));

        assertThat(recorder.events).containsExactly(new AvatarChangedEvent(userId, "character-knight", "animal-fox"));
    }

    @Test
    @DisplayName("같은 값으로 바꾸면 이벤트를 내지 않는다")
    void noEventWhenUnchanged() {
        long userId = newUser();
        own(userId, "character-knight");
        meService.changeAvatar(userId, new AvatarRequest("character-knight", null));
        recorder.events.clear();

        meService.changeAvatar(userId, new AvatarRequest("character-knight", null));

        assertThat(recorder.events).isEmpty();
    }

    @Test
    @DisplayName("바꾸는 트랜잭션이 롤백되면 이벤트도 나가지 않고 값도 그대로다")
    void noEventWhenRolledBack() {
        long userId = newUser();
        own(userId, "character-zombie", "animal-crab");

        transactionTemplate.executeWithoutResult(status -> {
            meService.changeAvatar(userId, new AvatarRequest("character-zombie", "animal-crab"));
            status.setRollbackOnly();
        });

        assertThat(recorder.events).isEmpty();
        assertThat(meService.findAvatar(userId)).isEqualTo(new AvatarLook("character-male-a", null));
    }

    private void own(long userId, String... modelNames) {
        TestUsers.ownAvatarItems(jdbcTemplate, userId, modelNames);
    }

    private long newUser() {
        long userId = userRepository
                .saveAndFlush(User.signUpWithGoogle("바뀜" + SEQ.incrementAndGet()))
                .getId();
        userIds.add(userId);
        return userId;
    }

    @TestConfiguration
    static class RecorderConfig {
        @Bean
        Recorder avatarChangedRecorder() {
            return new Recorder();
        }
    }

    static class Recorder {
        final List<AvatarChangedEvent> events = new CopyOnWriteArrayList<>();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        void on(AvatarChangedEvent event) {
            events.add(event);
        }
    }
}
