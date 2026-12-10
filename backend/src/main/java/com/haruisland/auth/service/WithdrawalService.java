package com.haruisland.auth.service;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.dto.Password;
import com.haruisland.auth.dto.WithdrawalPreviewResponse;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.SecurityErrorCode;
import com.haruisland.island.IslandFacade;
import com.haruisland.island.OwnedIsland;
import com.haruisland.shop.ShopFacade;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원 탈퇴의 미리보기와 본인 확인 (specs/auth.md "회원 탈퇴"). 실제 탈퇴 처리는 {@link WithdrawalProcessor}가 한 트랜잭션으로 한다. */
@Service
@RequiredArgsConstructor
public class WithdrawalService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordAttemptLimiter attemptLimiter;
    private final IslandFacade islandFacade;
    private final ShopFacade shopFacade;
    private final WithdrawalProcessor withdrawalProcessor;

    /** 탈퇴하면 사라지는 것: 내 섬 이름, 섬에서 나가게 되는 섬원 수, 재화 잔액. 경고 화면이 실제 값으로 보여 준다. */
    @Transactional(readOnly = true)
    public WithdrawalPreviewResponse preview(Long userId) {
        notWithdrawnUser(userId);
        Optional<OwnedIsland> island = islandFacade.findOwnedIsland(userId);
        return new WithdrawalPreviewResponse(
                island.map(OwnedIsland::name).orElse(null),
                island.map(OwnedIsland::memberCount).orElse(0L),
                shopFacade.balanceOf(userId));
    }

    /**
     * 본인 확인을 하고 탈퇴시킨다.
     *
     * <p><b>{@code @Transactional}을 붙이지 않는다.</b> 본인 확인에서 읽은 회원이 탈퇴 트랜잭션에 남아 있으면, {@link WithdrawalProcessor}가
     * 잠금을 잡은 뒤에도 그 옛 값을 보게 되어 그사이 커밋된 정지·탈퇴를 놓친다.
     *
     * @param password 본인 확인용 비밀번호
     * @param clientIp 비밀번호 실패 횟수를 세는 기준. 로그인 실패와 같은 횟수에 더한다
     * @throws BusinessException 관리자 {@code 409 ADMIN_WITHDRAWAL_FORBIDDEN}, 비밀번호가 없거나 틀림 {@code 400 REAUTH_FAILED}, 실패가
     *     한도를 넘음 {@code 429 TOO_MANY_REQUESTS}, 정지된 계정 {@code 403 ACCOUNT_SUSPENDED}
     */
    public void withdraw(Long userId, String password, String clientIp) {
        User user = notWithdrawnUser(userId);
        if (user.getRole() == Role.ADMIN) {
            throw new BusinessException(AuthErrorCode.ADMIN_WITHDRAWAL_FORBIDDEN);
        }
        if (!user.hasPassword()) {
            // 구글로만 가입한 회원은 구글에 한 번 더 로그인해 확인한다. 그 확인이 생기기 전까지는 탈퇴할 수 없다.
            throw new BusinessException(AuthErrorCode.REAUTH_FAILED, "구글 계정으로 본인 확인이 필요합니다");
        }
        confirmPassword(user, password, clientIp);
        withdrawalProcessor.withdraw(userId);
    }

    private void confirmPassword(User user, String password, String clientIp) {
        attemptLimiter.begin(user.getEmail(), clientIp);
        // BCrypt는 72바이트까지만 봐서, 넘는 값은 비교하지 않고 틀린 것으로 본다 (LoginService와 같음).
        boolean matches = password != null
                && password.getBytes(StandardCharsets.UTF_8).length <= Password.MAX_BYTES
                && user.passwordMatches(password, passwordEncoder);
        if (!matches) {
            attemptLimiter.failed(user.getEmail(), clientIp);
            throw new BusinessException(AuthErrorCode.REAUTH_FAILED, "비밀번호가 올바르지 않습니다");
        }
        attemptLimiter.succeeded(user.getEmail(), clientIp);
    }

    /** 탈퇴한 회원의 토큰은 탈퇴할 때 막지만, 그 처리가 실패했을 때를 대비해 여기서도 로그인하지 않은 것으로 답한다. */
    private User notWithdrawnUser(Long userId) {
        return userRepository
                .findNotWithdrawnById(userId)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.ACCESS_TOKEN_INVALID));
    }
}
