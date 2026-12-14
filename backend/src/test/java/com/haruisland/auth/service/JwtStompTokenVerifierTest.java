package com.haruisland.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.common.security.AccessBlockChecker;
import com.haruisland.common.security.AccessToken;
import com.haruisland.common.security.AccessTokenVerifier;
import com.haruisland.common.security.Role;
import com.haruisland.common.websocket.StompTokenVerifier.VerifiedToken;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;

/** Redis 장애는 실제 컨테이너로 만들기 어려워서, 읽기가 실패한 상황을 만들어 확인한다. 정상 동작은 StompConnectAuthTest가 확인한다. */
class JwtStompTokenVerifierTest {

    @Test
    @DisplayName("Redis에서 지금 familyId를 읽지 못하면 막지 않고 통과시킨다")
    void passesWhenRedisIsDown() {
        Instant expiresAt = Instant.parse("2026-12-04T03:30:00Z");
        AccessTokenVerifier accessTokenVerifier = mock(AccessTokenVerifier.class);
        when(accessTokenVerifier.verify("token"))
                .thenReturn(new AccessToken(7L, Role.USER, "family", Instant.parse("2026-12-04T03:00:00Z"), expiresAt));
        RefreshTokenStore refreshTokenStore = mock(RefreshTokenStore.class);
        when(refreshTokenStore.currentFamilyId(7L)).thenThrow(new RedisConnectionFailureException("연결 실패 (테스트)"));

        JwtStompTokenVerifier verifier =
                new JwtStompTokenVerifier(accessTokenVerifier, refreshTokenStore, mock(AccessBlockChecker.class));

        VerifiedToken verified = verifier.verify("token");
        assertThat(verified.user().userId()).isEqualTo(7L);
        assertThat(verified.expiresAt()).isEqualTo(expiresAt);
    }
}
