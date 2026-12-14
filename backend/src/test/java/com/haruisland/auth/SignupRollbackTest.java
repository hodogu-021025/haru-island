package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.repository.UserRepository;
import com.haruisland.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 가입 이벤트 리스너가 실패하면 가입도 취소되는지 (specs/users.md: "리스너 안에서 예외가 나면 가입 전체가 취소됩니다").
 *
 * <p>일부러 실패하는 리스너를 이 테스트에만 등록한다. 특정 닉네임으로 가입할 때만 실패하므로 다른 기능의 리스너에는 영향이 없다.
 */
@IntegrationTest
class SignupRollbackTest {

    private static final String FAILING_NICKNAME = "롤백확인";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @TestConfiguration
    static class FailingListenerConfig {

        @Bean
        FailingSignupListener failingSignupListener() {
            return new FailingSignupListener();
        }
    }

    static class FailingSignupListener {

        @EventListener
        void onSignUp(UserSignedUpEvent event) {
            if (FAILING_NICKNAME.equals(event.nickname())) {
                throw new IllegalStateException("리스너 실패 (테스트)");
            }
        }
    }

    @Test
    @DisplayName("가입 이벤트 리스너가 실패하면 500이고, 회원도 지갑도 남지 않는다")
    void rollsBackWhenListenerFails() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "rollback@example.com", "password": "password1!", "nickname": "%s"}
                                """.formatted(FAILING_NICKNAME)))
                .andExpect(status().isInternalServerError());

        assertThat(userRepository.findByEmail("rollback@example.com")).isEmpty();
        assertThat(userRepository.existsByNickname(FAILING_NICKNAME)).isFalse();
    }
}
