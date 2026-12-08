package com.haruisland.auth.service;

import com.haruisland.auth.AvatarChangedEvent;
import com.haruisland.auth.AvatarLook;
import com.haruisland.auth.domain.AvatarCatalog;
import com.haruisland.auth.domain.SocialProvider;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.dto.AvatarRequest;
import com.haruisland.auth.dto.AvatarResponse;
import com.haruisland.auth.dto.MeResponse;
import com.haruisland.auth.repository.SocialAccountRepository;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.SecurityErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 로그인한 회원의 정보 조회와 아바타 바꾸기 (specs/auth.md). */
@Service
@RequiredArgsConstructor
public class MeService {

    private final UserRepository userRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 토큰에는 회원 번호와 권한만 있어서 나머지는 DB에서 읽는다.
     *
     * <p>탈퇴한 회원의 토큰은 탈퇴할 때 막지만, 그 처리가 실패했을 때를 대비해 여기서도 로그인하지 않은 것으로 답한다.
     */
    @Transactional(readOnly = true)
    public MeResponse me(Long userId) {
        User user = activeUser(userId);
        return MeResponse.from(user, socialAccountRepository.existsByUserIdAndProvider(userId, SocialProvider.GOOGLE));
    }

    /**
     * 아바타 캐릭터와 펫을 바꾼다. 실제로 바뀌었을 때만 {@link AvatarChangedEvent}를 발행한다 (받는 쪽은 커밋 뒤에 처리).
     *
     * <p>정지된 회원은 JWT 필터가 먼저 막는다 ({@code 403 ACCOUNT_SUSPENDED}). 필터의 차단 표시는 Redis에 있어서 Redis 장애 때는 통과할 수
     * 있지만, 바뀌는 것이 아바타뿐이라 여기서 다시 막지 않는다.
     */
    @Transactional
    public AvatarResponse changeAvatar(Long userId, AvatarRequest request) {
        User user = activeUser(userId);
        if (user.changeAvatar(request.character(), request.pet())) {
            eventPublisher.publishEvent(
                    new AvatarChangedEvent(user.getId(), user.getAvatarCharacter(), user.getAvatarPet()));
        }
        return AvatarResponse.from(user);
    }

    /** 그 회원의 아바타. 없는 회원이면 기본 캐릭터, 펫 없음 ({@code AuthFacade.findAvatar}). */
    @Transactional(readOnly = true)
    public AvatarLook findAvatar(Long userId) {
        return userRepository
                .findById(userId)
                .map(user -> new AvatarLook(user.getAvatarCharacter(), user.getAvatarPet()))
                .orElseGet(() -> new AvatarLook(AvatarCatalog.DEFAULT_CHARACTER, null));
    }

    private User activeUser(Long userId) {
        return userRepository
                .findById(userId)
                .filter(user -> !user.isWithdrawn())
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.ACCESS_TOKEN_INVALID));
    }
}
