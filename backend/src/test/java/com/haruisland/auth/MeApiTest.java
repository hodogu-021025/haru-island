package com.haruisland.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.auth.service.TokenIssuer;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 내 정보 조회 (specs/auth.md). */
@IntegrationTest
class MeApiTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String HASH = "$2a$10$abcdefghijklmnopqrstuuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    TokenIssuer tokenIssuer;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Access Token의 회원 번호로 내 정보를 준다")
    void me() throws Exception {
        int n = SEQ.incrementAndGet();
        User user = userRepository.saveAndFlush(User.signUpWithEmail("me" + n + "@example.com", HASH, "내정보" + n));

        me(user.getId(), Role.USER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.getId()))
                .andExpect(jsonPath("$.email").value("me" + n + "@example.com"))
                .andExpect(jsonPath("$.nickname").value("내정보" + n))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.hasPassword").value(true))
                .andExpect(jsonPath("$.avatar.character").value("character-male-a"))
                .andExpect(jsonPath("$.length()").value(6));
    }

    @Test
    @DisplayName("구글로만 가입한 회원은 이메일이 null이고 비밀번호가 없다 (필드는 빼지 않는다)")
    void meOfGoogleOnlyUser() throws Exception {
        User user = userRepository.saveAndFlush(User.signUpWithGoogle("구글" + SEQ.incrementAndGet()));

        me(user.getId(), Role.USER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.hasPassword").value(false))
                .andExpect(jsonPath("$.length()").value(6));
    }

    @Test
    @DisplayName("권한은 토큰이 아니라 DB의 값을 준다")
    void roleComesFromDatabase() throws Exception {
        int n = SEQ.incrementAndGet();
        User user = userRepository.saveAndFlush(User.signUpWithEmail("me" + n + "@example.com", HASH, "내정보" + n));
        jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", user.getId());

        me(user.getId(), Role.USER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    @DisplayName("토큰이 없으면 401 ACCESS_TOKEN_INVALID")
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCESS_TOKEN_INVALID"));
    }

    @Test
    @DisplayName("탈퇴했거나 없는 회원의 토큰이면 401 ACCESS_TOKEN_INVALID")
    void rejectsWithdrawnOrUnknownUser() throws Exception {
        User user = userRepository.saveAndFlush(User.signUpWithGoogle("탈퇴" + SEQ.incrementAndGet()));
        jdbcTemplate.update(
                "UPDATE users SET status = 'WITHDRAWN', nickname = NULL, withdrawn_at = now() WHERE id = ?",
                user.getId());

        me(user.getId(), Role.USER)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCESS_TOKEN_INVALID"));
        me(Long.MAX_VALUE, Role.USER)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCESS_TOKEN_INVALID"));
    }

    private ResultActions me(long userId, Role role) throws Exception {
        String token = tokenIssuer.issueAccessToken(userId, role, "family").value();
        return mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }
}
