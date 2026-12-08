package com.haruisland.auth.service;

import com.haruisland.auth.UserSignedUpEvent;
import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.GoogleIdentity;
import com.haruisland.auth.domain.SocialAccount;
import com.haruisland.auth.domain.SocialProvider;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.repository.SocialAccountRepository;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.ConstraintNames;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 구글 계정으로 회원을 찾고 만드는 DB 작업. 트랜잭션을 이 클래스에만 두어, 가입이 실패하면 회원·구글 계정·내 섬·지갑이 함께 취소되게 한다.
 * 로그인 처리(Redis)는 {@link GoogleSignupService}가 트랜잭션 밖에서 한다.
 */
@Service
@RequiredArgsConstructor
class GoogleAccountService {

    private static final String GOOGLE_ACCOUNT_CONSTRAINT = "uk_social_accounts_provider_provider_user_id";

    private final UserRepository userRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final ApplicationEventPublisher eventPublisher;

    /** 그 구글 계정이 연결된 회원 번호. */
    @Transactional(readOnly = true)
    public Optional<Long> findUserId(String sub) {
        return socialAccountRepository
                .findByProviderAndProviderUserId(SocialProvider.GOOGLE, sub)
                .map(SocialAccount::getUserId);
    }

    /**
     * 회원과 구글 계정을 만들고 {@link UserSignedUpEvent}를 발행한다 (내 섬·지갑은 리스너가 같은 트랜잭션에서 만든다).
     *
     * @return 새 회원 번호
     * @throws BusinessException 닉네임이 이미 쓰임 {@code 409 DUPLICATE_NICKNAME}
     * @throws GoogleAccountAlreadyLinkedException 확인과 저장 사이에 같은 구글 계정으로 다른 가입이 먼저 끝남. 이 트랜잭션은 취소된다
     */
    @Transactional
    public Long create(GoogleIdentity identity, String nickname) {
        if (userRepository.existsByNickname(nickname)) {
            throw new BusinessException(AuthErrorCode.DUPLICATE_NICKNAME);
        }
        User user = saveAndFlush(() -> userRepository.saveAndFlush(User.signUpWithGoogle(nickname)));
        saveAndFlush(() -> socialAccountRepository.saveAndFlush(SocialAccount.google(user.getId(), identity)));
        eventPublisher.publishEvent(new UserSignedUpEvent(user.getId(), user.getNickname()));
        return user.getId();
    }

    /**
     * 바로 flush해서 unique 제약 위반이 커밋 때가 아니라 여기서 나게 하고, 제약 이름을 보고 알맞은 예외로 바꾼다.
     *
     * <p>동시에 같은 닉네임이나 같은 구글 계정으로 가입하면, 나중 요청은 먼저 요청이 커밋될 때까지 기다렸다가 제약 위반이 난다.
     */
    private static <T> T saveAndFlush(Supplier<T> save) {
        try {
            return save.get();
        } catch (DataIntegrityViolationException e) {
            String constraint = ConstraintNames.of(e);
            if (DbConstraints.USERS_NICKNAME.equals(constraint)) {
                throw new BusinessException(AuthErrorCode.DUPLICATE_NICKNAME);
            }
            if (GOOGLE_ACCOUNT_CONSTRAINT.equals(constraint)) {
                throw new GoogleAccountAlreadyLinkedException();
            }
            throw e;
        }
    }

    /** 같은 구글 계정으로 다른 가입이 먼저 끝남. 받는 쪽은 먼저 가입된 그 회원으로 로그인시킨다. */
    static class GoogleAccountAlreadyLinkedException extends RuntimeException {
        GoogleAccountAlreadyLinkedException() {
            super("google account already linked", null, false, false);
        }
    }
}
