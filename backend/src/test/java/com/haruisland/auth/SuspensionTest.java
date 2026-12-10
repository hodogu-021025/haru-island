package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.domain.UserStatus;
import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.auth.service.TokenIssuer;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.SecurityRedisKeys;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import com.haruisland.support.TestUsers;
import com.haruisland.world.WorldFacade;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 관리자 정지·정지 해제 입구 {@link AuthFacade#suspend}·{@link AuthFacade#unsuspend} (specs/admin.md "정지", specs/auth.md "관리자
 * 정지·해제").
 *
 * <p>DB 변경과 커밋 뒤 처리(Redis 정지 표시, Refresh Token 삭제, 연결 끊기)를 함께 확인한다. 연결 끊기는 world 기능의 일이라
 * {@link WorldFacade}를 목으로 두고 불렸는지만 본다.
 */
@IntegrationTest
class SuspensionTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    AuthFacade authFacade;

    @Autowired
    UserRepository userRepository;

    @Autowired
    RefreshTokenStore refreshTokenStore;

    @Autowired
    TokenIssuer tokenIssuer;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    ApplicationEventPublisher eventPublisher;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MutableClock clock;

    @MockitoBean
    WorldFacade worldFacade;

    /** 이 테스트가 만든 회원. 실제로 커밋하므로 끝나면 지운다. */
    private final List<Long> createdUserIds = new ArrayList<>();

    private Instant now;

    @BeforeEach
    void fixClock() {
        // 발급한 Access Token이 앱 시계로 검증되므로 실제 시각 가까이에 고정한다.
        now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(now);
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        redisTemplate.delete(
                createdUserIds.stream().map(SecurityRedisKeys::suspended).toList());
        TestUsers.delete(jdbcTemplate, redisTemplate, createdUserIds);
    }

    // ---------------------------------------------------------------- 정지

    @Test
    @DisplayName("정지하면 DB에 기한을 남기고, 커밋 뒤 정지 표시를 쓰고 로그인 기록을 지우고 연결을 4007로 끊는다")
    void suspend() {
        long userId = newUser();
        refreshTokenStore.replace(userId, "family-1", "jti-1");
        Instant until = now.plus(Duration.ofDays(7));

        authFacade.suspend(userId, until);

        User user = userRepository.findById(userId).orElseThrow();
        assertThat(user.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        assertThat(user.getSuspendedUntil()).isEqualTo(until);
        assertThat(redisTemplate.opsForValue().get(SecurityRedisKeys.suspended(userId)))
                .isEqualTo(until.toString());
        assertThat(redisTemplate.getExpire(SecurityRedisKeys.suspended(userId), TimeUnit.SECONDS))
                .isBetween(
                        Duration.ofDays(7).minusMinutes(1).toSeconds(),
                        Duration.ofDays(7).toSeconds());
        assertThat(refreshTokenStore.currentFamilyId(userId)).isNull();
        verify(worldFacade).disconnect(userId, WsCloseReason.ACCOUNT_SUSPENDED);
    }

    @Test
    @DisplayName("기한 없는 정지는 기한을 비워 두고, 정지 표시를 permanent로 사라지지 않게 쓴다")
    void suspendPermanently() {
        long userId = newUser();

        authFacade.suspend(userId, null);

        User user = userRepository.findById(userId).orElseThrow();
        assertThat(user.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        assertThat(user.getSuspendedUntil()).isNull();
        assertThat(redisTemplate.opsForValue().get(SecurityRedisKeys.suspended(userId)))
                .isEqualTo(SecurityRedisKeys.PERMANENT_SUSPENSION);
        assertThat(redisTemplate.getExpire(SecurityRedisKeys.suspended(userId))).isEqualTo(-1L);
    }

    @Test
    @DisplayName("이미 정지 중이면 기한을 새 값으로 바꾼다")
    void suspendAgainChangesUntil() {
        long userId = newUser();
        authFacade.suspend(userId, null);
        Instant until = now.plus(Duration.ofDays(1));

        authFacade.suspend(userId, until);

        assertThat(userRepository.findById(userId).orElseThrow().getSuspendedUntil())
                .isEqualTo(until);
        assertThat(redisTemplate.opsForValue().get(SecurityRedisKeys.suspended(userId)))
                .isEqualTo(until.toString());
        assertThat(redisTemplate.getExpire(SecurityRedisKeys.suspended(userId), TimeUnit.SECONDS))
                .isPositive();
    }

    @Test
    @DisplayName("부른 쪽 트랜잭션이 롤백되면 정지도, 커밋 뒤 처리도 일어나지 않는다")
    void noSideEffectsWhenRolledBack() {
        long userId = newUser();
        refreshTokenStore.replace(userId, "family-1", "jti-1");

        transactionTemplate.executeWithoutResult(status -> {
            authFacade.suspend(userId, null);
            status.setRollbackOnly();
        });

        assertThat(userRepository.findById(userId).orElseThrow().getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(redisTemplate.hasKey(SecurityRedisKeys.suspended(userId))).isFalse();
        assertThat(refreshTokenStore.currentFamilyId(userId)).isEqualTo("family-1");
        verify(worldFacade, never()).disconnect(anyLong(), any());
    }

    @Test
    @DisplayName("커밋 뒤 처리 전에 해제가 먼저 커밋됐으면, 늦게 온 정지 처리는 DB를 따라 표시를 지우고 로그인과 연결을 그대로 둔다")
    void lateSuspendHandlingFollowsDb() {
        long userId = newUser();
        refreshTokenStore.replace(userId, "family-1", "jti-1");
        redisTemplate.opsForValue().set(SecurityRedisKeys.suspended(userId), SecurityRedisKeys.PERMANENT_SUSPENSION);

        // DB는 ACTIVE인데 정지 이벤트의 커밋 뒤 처리가 뒤늦게 실행되는 경우
        transactionTemplate.executeWithoutResult(
                status -> eventPublisher.publishEvent(new MemberSuspendedEvent(userId, null)));

        assertThat(redisTemplate.hasKey(SecurityRedisKeys.suspended(userId))).isFalse();
        assertThat(refreshTokenStore.currentFamilyId(userId)).isEqualTo("family-1");
        verify(worldFacade, never()).disconnect(anyLong(), any());
    }

    // ---------------------------------------------------------------- 해제

    @Test
    @DisplayName("해제하면 ACTIVE로 되돌리고 기한을 비우고, 커밋 뒤 정지 표시를 지운다")
    void unsuspend() {
        long userId = newUser();
        authFacade.suspend(userId, now.plus(Duration.ofDays(7)));

        authFacade.unsuspend(userId);

        User user = userRepository.findById(userId).orElseThrow();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getSuspendedUntil()).isNull();
        assertThat(redisTemplate.hasKey(SecurityRedisKeys.suspended(userId))).isFalse();
    }

    @Test
    @DisplayName("정지 중이 아닌 회원을 해제해도 오류가 아니고, 남아 있던 정지 표시는 지운다")
    void unsuspendActiveMember() {
        long userId = newUser();
        redisTemplate.opsForValue().set(SecurityRedisKeys.suspended(userId), SecurityRedisKeys.PERMANENT_SUSPENSION);

        authFacade.unsuspend(userId);

        assertThat(userRepository.findById(userId).orElseThrow().getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(redisTemplate.hasKey(SecurityRedisKeys.suspended(userId))).isFalse();
    }

    // ---------------------------------------------------------------- 남은 Access Token

    @Test
    @DisplayName("정지하면 남은 Access Token이 바로 403 ACCOUNT_SUSPENDED이고, 해제하면 다시 쓸 수 있다")
    void blocksRemainingAccessToken() throws Exception {
        long userId = newUser();
        String accessToken =
                tokenIssuer.issueAccessToken(userId, Role.USER, "family-1").value();
        me(accessToken).andExpect(status().isOk());

        authFacade.suspend(userId, now.plus(Duration.ofDays(3)));
        me(accessToken)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));

        authFacade.unsuspend(userId);
        me(accessToken).andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- 예외

    @Test
    @DisplayName("없는 회원이면 404 NOT_FOUND")
    void notFound() {
        long missing = Long.MAX_VALUE;

        assertThatThrownBy(() -> authFacade.suspend(missing, null))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
        assertThatThrownBy(() -> authFacade.unsuspend(missing))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    @Test
    @DisplayName("탈퇴한 회원이면 정지·해제 모두 409 MEMBER_WITHDRAWN이고 아무것도 바꾸지 않는다")
    void withdrawn() {
        long userId = newUser();
        jdbcTemplate.update(
                "UPDATE users SET status = 'WITHDRAWN', nickname = NULL, withdrawn_at = now() WHERE id = ?", userId);

        assertThatThrownBy(() -> authFacade.suspend(userId, null))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.MEMBER_WITHDRAWN));
        assertThatThrownBy(() -> authFacade.unsuspend(userId))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.MEMBER_WITHDRAWN));
        assertThat(userRepository.findById(userId).orElseThrow().getStatus()).isEqualTo(UserStatus.WITHDRAWN);
        assertThat(redisTemplate.hasKey(SecurityRedisKeys.suspended(userId))).isFalse();
    }

    @Test
    @DisplayName("기한이 지금이거나 지났으면 IllegalArgumentException이고 정지하지 않는다")
    void rejectsPastUntil() {
        long userId = newUser();

        assertThatThrownBy(() -> authFacade.suspend(userId, now)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> authFacade.suspend(userId, now.minusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(userRepository.findById(userId).orElseThrow().getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    private ResultActions me(String accessToken) throws Exception {
        return mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private long newUser() {
        long id = userRepository
                .saveAndFlush(User.signUpWithGoogle("정지입구" + SEQ.incrementAndGet()))
                .getId();
        createdUserIds.add(id);
        return id;
    }
}
