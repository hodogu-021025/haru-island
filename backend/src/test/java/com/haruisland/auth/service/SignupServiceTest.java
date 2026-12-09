package com.haruisland.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.dto.SignupRequest;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
import java.sql.SQLException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 중복 확인과 저장 사이에 다른 가입이 끼어든 경우. 실제 DB로는 순서를 맞춰 재현하기 어려워서, 저장할 때 DB가 제약 위반을 알린 상황을 만들어 확인한다.
 * DB가 실제로 이 제약 이름을 알려 주는지는 SignupApiTest가 확인한다.
 */
class SignupServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final SignupService signupService = new SignupService(
            userRepository,
            passwordEncoder,
            mock(ApplicationEventPublisher.class),
            new TransactionTemplate(mock(PlatformTransactionManager.class)));

    private final SignupRequest request = new SignupRequest("a@b.com", "password1!", "하루");

    @Test
    @DisplayName("이메일 unique 제약에 걸리면 409 DUPLICATE_EMAIL")
    void mapsEmailConstraint() {
        failSaveWith("uk_users_email");

        assertThatThrownBy(() -> signupService.signUp(request))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(AuthErrorCode.DUPLICATE_EMAIL);
    }

    @Test
    @DisplayName("닉네임 unique 제약에 걸리면 409 DUPLICATE_NICKNAME")
    void mapsNicknameConstraint() {
        failSaveWith("uk_users_nickname");

        assertThatThrownBy(() -> signupService.signUp(request))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(AuthErrorCode.DUPLICATE_NICKNAME);
    }

    @Test
    @DisplayName("다른 제약이면 바꾸지 않고 그대로 던진다 (공통 처리기가 409 CONFLICT로 응답)")
    void rethrowsOtherConstraints() {
        failSaveWith("ck_users_nickname_chars");

        assertThatThrownBy(() -> signupService.signUp(request))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(e -> assertThat(e).isNotInstanceOf(BusinessException.class));
    }

    @Test
    @DisplayName("가입 요청을 문자열로 바꿔도 비밀번호와 이메일은 보이지 않는다 (로그에 남지 않게)")
    void requestHidesPasswordAndEmail() {
        assertThat(request.toString()).doesNotContain("password1!", "a@b.com").contains("하루");
    }

    private void failSaveWith(String constraint) {
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
        when(userRepository.existsByEmail(anyString())).thenReturn(false);
        when(userRepository.existsByNickname(anyString())).thenReturn(false);
        when(userRepository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException(
                        "duplicate",
                        new org.hibernate.exception.ConstraintViolationException(
                                "duplicate", new SQLException("duplicate"), constraint)));
    }
}
