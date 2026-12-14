package com.haruisland.auth.oauth;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.repository.OAuthAuthorizationRequestStore;
import com.haruisland.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/** Redis가 멈춰 인가 요청을 두거나 꺼내지 못해도 백엔드 오류 화면이 아니라 프론트 로그인 화면으로 보낸다 (specs/auth.md "구글 로그인"). */
@IntegrationTest
class GoogleLoginRedisDownTest {

    private static final String FAILED = "http://localhost:5173/login?error=OAUTH_FAILED";

    @Autowired
    MockMvc mockMvc;

    @MockitoSpyBean
    OAuthAuthorizationRequestStore store;

    @Test
    @DisplayName("시작할 때 인가 요청을 두지 못하면 OAUTH_FAILED")
    void startWhileRedisDown() throws Exception {
        doThrow(new RedisConnectionFailureException("멈춤")).when(store).save(any(), any());

        mockMvc.perform(get("/oauth2/authorization/google"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(FAILED));
    }

    @Test
    @DisplayName("콜백에서 인가 요청을 꺼내지 못하면 OAUTH_FAILED")
    void callbackWhileRedisDown() throws Exception {
        doThrow(new RedisConnectionFailureException("멈춤")).when(store).take(anyString());

        mockMvc.perform(get("/login/oauth2/code/google")
                        .param("code", "c")
                        .param("state", "s")
                        .cookie(new Cookie("oauth2_auth_request", "아무-ID")))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(FAILED));
    }
}
