package com.haruisland.auth.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.dto.LoginRequest;
import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.ratelimit.RateLimit;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.security.JwtProperties;
import com.haruisland.common.security.Role;
import com.haruisland.common.time.AppTime;
import com.haruisland.world.WorldFacade;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Redis 장애는 실제 컨테이너로 만들기 어려워서, 저장이 실패한 상황을 만들어 확인한다. 정상 동작은 LoginApiTest가 확인한다. */
class LoginServiceTest {

    @Test
    @DisplayName("Refresh Token을 Redis에 저장하지 못하면 로그인을 성공시키지 않는다 (공통 처리기가 500으로 응답)")
    void failsWhenRefreshTokenCannotBeStored() {
        JwtProperties jwtProperties = new JwtProperties("a".repeat(32), Duration.ofMinutes(30), Duration.ofDays(14));
        RateLimit limit = new RateLimit(5, Duration.ofMinutes(15));
        RateLimitProperties limits = new RateLimitProperties(
                limit, limit, limit, limit, limit, 50, limit, limit, limit, limit, limit, limit, limit, limit, limit,
                limit);

        User user = mock(User.class);
        when(user.getId()).thenReturn(7L);
        when(user.passwordMatches(anyString(), any())).thenReturn(true);
        UserRepository userRepository = mock(UserRepository.class);
        when(userRepository.findByEmail("a@b.com")).thenReturn(Optional.of(user));
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
        LoginAccountService loginAccountService = mock(LoginAccountService.class);
        when(loginAccountService.liftExpiredSuspensionOrReject(7L)).thenReturn(Role.USER);
        RefreshTokenStore refreshTokenStore = mock(RefreshTokenStore.class);
        doThrow(new RedisConnectionFailureException("연결 실패 (테스트)"))
                .when(refreshTokenStore)
                .replace(anyLong(), anyString(), anyString());

        // 실패 횟수 제한은 이 테스트와 상관없으므로 시도를 허락한다 (가짜의 기본값 false면 429에서 멈춘다).
        RateLimiter rateLimiter = mock(RateLimiter.class);
        when(rateLimiter.tryAttempt(anyString(), anyString(), any())).thenReturn(true);

        LoginService loginService = new LoginService(
                userRepository,
                passwordEncoder,
                new PasswordAttemptLimiter(rateLimiter, limits),
                new LoginProcessor(
                        loginAccountService,
                        new TokenIssuer(jwtProperties, new AppTime(Clock.systemUTC())),
                        refreshTokenStore,
                        mock(WorldFacade.class)));

        assertThatThrownBy(() -> loginService.login(new LoginRequest("a@b.com", "password1!"), "203.0.113.7"))
                .isInstanceOf(RedisConnectionFailureException.class);
    }
}
