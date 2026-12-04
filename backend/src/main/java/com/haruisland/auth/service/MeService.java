package com.haruisland.auth.service;

import com.haruisland.auth.dto.MeResponse;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.SecurityErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 로그인한 회원의 정보 조회 (specs/auth.md). */
@Service
@RequiredArgsConstructor
public class MeService {

    private final UserRepository userRepository;

    /**
     * 토큰에는 회원 번호와 권한만 있어서 나머지는 DB에서 읽는다.
     *
     * <p>탈퇴한 회원의 토큰은 탈퇴할 때 막지만, 그 처리가 실패했을 때를 대비해 여기서도 로그인하지 않은 것으로 답한다.
     */
    @Transactional(readOnly = true)
    public MeResponse me(Long userId) {
        return userRepository
                .findById(userId)
                .filter(user -> !user.isWithdrawn())
                .map(MeResponse::from)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.ACCESS_TOKEN_INVALID));
    }
}
