package com.haruisland.auth.service;

import com.haruisland.auth.UserSignedUpEvent;
import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.dto.NicknameCheckResponse;
import com.haruisland.auth.dto.SignupRequest;
import com.haruisland.auth.dto.SignupResponse;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 이메일 회원가입과 닉네임 중복 확인 (auth-design ①). */
@Service
@RequiredArgsConstructor
public class SignupService {

    private static final String EMAIL_CONSTRAINT = "uk_users_email";
    private static final String NICKNAME_CONSTRAINT = "uk_users_nickname";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 회원을 만들고 {@link UserSignedUpEvent}를 발행한다. 내 섬·지갑은 각 기능의 리스너가 같은 트랜잭션 안에서 만들고, 리스너가 실패하면
     * 가입도 취소된다.
     */
    @Transactional
    public SignupResponse signUp(SignupRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new BusinessException(AuthErrorCode.DUPLICATE_EMAIL);
        }
        if (userRepository.existsByNickname(request.nickname())) {
            throw new BusinessException(AuthErrorCode.DUPLICATE_NICKNAME);
        }
        User user = saveNewUser(
                User.signUpWithEmail(request.email(), passwordEncoder.encode(request.password()), request.nickname()));
        eventPublisher.publishEvent(new UserSignedUpEvent(user.getId(), user.getNickname()));
        return SignupResponse.from(user);
    }

    @Transactional(readOnly = true)
    public NicknameCheckResponse checkNickname(String nickname) {
        return new NicknameCheckResponse(!userRepository.existsByNickname(nickname));
    }

    /**
     * 위의 중복 확인과 저장 사이에 같은 이메일·닉네임으로 다른 가입이 끼어들면 DB unique 제약이 막는다. 그 제약 이름을 보고 같은 409로 바꾼다.
     * 바로 flush해서 제약 위반이 커밋 때가 아니라 여기서 나게 한다.
     */
    private User saveNewUser(User user) {
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            String constraint = constraintName(e);
            if (EMAIL_CONSTRAINT.equals(constraint)) {
                throw new BusinessException(AuthErrorCode.DUPLICATE_EMAIL);
            }
            if (NICKNAME_CONSTRAINT.equals(constraint)) {
                throw new BusinessException(AuthErrorCode.DUPLICATE_NICKNAME);
            }
            throw e;
        }
    }

    private static String constraintName(DataIntegrityViolationException e) {
        return e.getCause() instanceof org.hibernate.exception.ConstraintViolationException cause
                ? cause.getConstraintName()
                : null;
    }
}
