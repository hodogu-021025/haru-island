package com.haruisland.auth.service;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AccountSuspendedException;
import com.haruisland.common.security.Role;
import com.haruisland.common.time.AppTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 로그인·재발급할 수 있는 회원인지 확인한다: 탈퇴하지 않았고, 정지 중이 아니다. 정지 기한이 지났으면 여기서 정지를 푼다.
 *
 * <p>DB를 바꾸는 부분(기한이 지난 정지 풀기)만 트랜잭션으로 묶으려고 {@link LoginService}·{@link TokenRefreshService}와 나눴다. 비밀번호
 * 비교(BCrypt)와 Redis는 트랜잭션 밖에서 해서 그동안 DB 연결을 잡고 있지 않는다.
 */
@Service
@RequiredArgsConstructor
class LoginAccountService {

    private final UserRepository userRepository;
    private final AppTime appTime;

    /**
     * 비밀번호가 맞은 회원이 로그인할 수 있는지. 비밀번호를 확인한 직후에 탈퇴했으면 틀린 비밀번호와 같은 {@code 401 LOGIN_FAILED}.
     *
     * @return 토큰에 넣을 권한
     * @throws AccountSuspendedException 아직 정지 중
     */
    @Transactional
    public Role liftExpiredSuspensionOrReject(Long userId) {
        return requireActive(userId, AuthErrorCode.LOGIN_FAILED);
    }

    /**
     * Refresh Token의 회원이 재발급받을 수 있는지. 탈퇴했거나 없으면 {@code 401 REFRESH_TOKEN_INVALID} (탈퇴 때 로그인 기록을 지우지만 그 정리가
     * 실패했을 때의 안전장치).
     *
     * @return 새 Access Token에 넣을 권한. 예전 토큰에서 복사하지 않고 DB에서 다시 읽는다 (그사이 권한이 바뀌었을 수 있다)
     * @throws AccountSuspendedException 아직 정지 중
     */
    @Transactional
    public Role requireRefreshableAccount(Long userId) {
        return requireActive(userId, AuthErrorCode.REFRESH_TOKEN_INVALID);
    }

    private Role requireActive(Long userId, AuthErrorCode whenMissing) {
        // 잠그고 읽는다. 정지를 푸는 사이 관리자가 다시 정지하거나 권한을 바꾸면, 그 변경을 옛 값으로 덮어쓰지 않게.
        User user = userRepository
                .findByIdForUpdate(userId)
                .filter(found -> !found.isWithdrawn())
                .orElseThrow(() -> new BusinessException(whenMissing));
        user.liftSuspensionIfExpired(appTime.now());
        if (user.isSuspended()) {
            throw new AccountSuspendedException(user.getSuspendedUntil());
        }
        return user.getRole();
    }
}
