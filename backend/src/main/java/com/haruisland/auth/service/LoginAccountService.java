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
 * 비밀번호가 맞은 회원이 지금 로그인할 수 있는 상태인지 확인한다.
 *
 * <p>로그인에서 DB를 바꾸는 부분(기한이 지난 정지 풀기)만 트랜잭션으로 묶으려고 {@link LoginService}와 나눴다. 비밀번호 비교(BCrypt)와
 * Redis 저장은 트랜잭션 밖에서 해서 그동안 DB 연결을 잡고 있지 않는다.
 */
@Service
@RequiredArgsConstructor
class LoginAccountService {

    private final UserRepository userRepository;
    private final AppTime appTime;

    /**
     * 정지 기한이 지났으면 <b>정지를 풀고</b>(DB 변경), 아직 정지 중이면 거부한다.
     *
     * @return 토큰에 넣을 권한
     * @throws AccountSuspendedException 아직 정지 중
     */
    @Transactional
    public Role liftExpiredSuspensionOrReject(Long userId) {
        // 비밀번호를 확인한 직후에 탈퇴했으면 여기서 걸린다. 틀린 비밀번호와 같은 응답을 준다.
        // 잠그고 읽는다. 정지를 푸는 사이 관리자가 다시 정지하거나 권한을 바꾸면, 그 변경을 옛 값으로 덮어쓰지 않게.
        User user = userRepository
                .findByIdForUpdate(userId)
                .filter(found -> !found.isWithdrawn())
                .orElseThrow(() -> new BusinessException(AuthErrorCode.LOGIN_FAILED));
        user.liftSuspensionIfExpired(appTime.now());
        if (user.isSuspended()) {
            throw new AccountSuspendedException(user.getSuspendedUntil());
        }
        return user.getRole();
    }
}
