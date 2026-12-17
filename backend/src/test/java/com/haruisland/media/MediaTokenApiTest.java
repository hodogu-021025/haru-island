package com.haruisland.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.media.config.LiveKitProperties;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import com.haruisland.world.WorldFacade;
import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * 섬 열린 공간 방 토큰 API (specs/media.md "토큰 발급"). 섬에 들어가 있는지는 {@link WorldFacade}를 가짜로 바꿔 정한다. 토큰은 만들기만 하고
 * LiveKit에는 접속하지 않으므로, 테스트 설정의 가짜 비밀값으로 풀어 LiveKit SDK가 만드는 것과 같은 모양인지 확인한다.
 */
@IntegrationTest
class MediaTokenApiTest {

    private static final Instant NOW = Instant.parse("2026-12-15T03:00:00Z");
    private static final long USER_ID = 20101;
    private static final long ISLAND_ID = 4;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MutableClock clock;

    @Autowired
    LiveKitProperties properties;

    @MockitoBean
    WorldFacade worldFacade;

    @BeforeEach
    void setUp() {
        clock.fixAt(NOW);
    }

    @AfterEach
    void tearDown() {
        clock.reset();
    }

    @Test
    @DisplayName("지금 그 섬에 들어가 있으면 그 섬 방 하나에만 들어갈 수 있는 10분짜리 토큰을 준다")
    void issuesTokenForCurrentIsland() throws Exception {
        given(worldFacade.isIn(USER_ID, ISLAND_ID)).willReturn(true);

        String body = mockMvc.perform(
                        post("/api/livekit/islands/{islandId}/token", ISLAND_ID).with(loggedInAs(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("ws://127.0.0.1:9"))
                .andExpect(jsonPath("$.roomName").value("island-4"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        Claims claims = parse(JsonPath.read(body, "$.token"));
        assertThat(claims.getIssuer()).isEqualTo("test-livekit-key");
        assertThat(claims.getSubject()).isEqualTo(String.valueOf(USER_ID));
        assertThat(claims.getExpiration().toInstant()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
        assertThat(claims.getIssuedAt().toInstant()).isEqualTo(NOW);
        assertThat(claims.getNotBefore()).isNull();
        assertThat(claims.get("video", Map.class))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "room", "island-4",
                        "roomJoin", true,
                        "canPublish", true,
                        "canSubscribe", true));
    }

    @Test
    @DisplayName("지금 그 섬에 들어가 있지 않으면 섬 멤버여도 403 NOT_ISLAND_MEMBER다")
    void rejectsWhenNotInIsland() throws Exception {
        given(worldFacade.isIn(USER_ID, ISLAND_ID)).willReturn(false);

        mockMvc.perform(post("/api/livekit/islands/{islandId}/token", ISLAND_ID).with(loggedInAs(USER_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ISLAND_MEMBER"))
                .andExpect(jsonPath("$.token").doesNotExist());
        // 회원 번호와 섬 번호가 둘 다 Long이라 순서가 바뀌어도 컴파일된다. 순서를 고정한다.
        verify(worldFacade).isIn(USER_ID, ISLAND_ID);
    }

    @Test
    @DisplayName("로그인하지 않으면 401이다")
    void requiresLogin() throws Exception {
        mockMvc.perform(post("/api/livekit/islands/{islandId}/token", ISLAND_ID))
                .andExpect(status().isUnauthorized());
    }

    private Claims parse(String token) {
        return Jwts.parser()
                .clock(() -> java.util.Date.from(NOW))
                .verifyWith(Keys.hmacShaKeyFor(properties.apiSecret().getBytes(StandardCharsets.UTF_8)))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private static RequestPostProcessor loggedInAs(long userId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority()))));
    }
}
