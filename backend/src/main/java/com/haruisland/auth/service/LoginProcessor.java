package com.haruisland.auth.service;

import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.common.security.AccountSuspendedException;
import com.haruisland.common.security.Role;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.world.WorldFacade;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 본인 확인이 끝난 회원을 로그인시킨다. 이메일 로그인, 구글 로그인, 구글 가입이 같은 코드를 쓴다.
 *
 * <p>로그인할 수 있는 회원인지 확인하고(정지 기한이 지났으면 여기서 풀림), 토큰을 만들고, Redis의 로그인 기록을 덮어쓴다. 그래서 다른 기기의
 * 로그인은 무효가 되고, 그 기기의 실시간 연결은 {@code 4004 OTHER_DEVICE_LOGIN}으로 끊긴다 (specs/world.md).
 */
@Service
@RequiredArgsConstructor
public class LoginProcessor {

    private final LoginAccountService loginAccountService;
    private final TokenIssuer tokenIssuer;
    private final RefreshTokenStore refreshTokenStore;
    private final WorldFacade worldFacade;

    /**
     * @throws AccountSuspendedException 아직 정지 중
     * @throws com.haruisland.common.error.BusinessException 본인 확인 직후 탈퇴했으면 {@code 401 LOGIN_FAILED}
     */
    public LoginResult login(Long userId) {
        Role role = loginAccountService.liftExpiredSuspensionOrReject(userId);

        // 로그인 한 번에 familyId 하나. 재발급해도 유지되고, 다른 기기에서 로그인하면 바뀐다.
        String familyId = UUID.randomUUID().toString();
        String jti = UUID.randomUUID().toString();
        IssuedToken accessToken = tokenIssuer.issueAccessToken(userId, role, familyId);
        IssuedToken refreshToken = tokenIssuer.issueRefreshToken(userId, familyId, jti);
        // 저장에 실패하면 예외가 그대로 나가 500이 된다. 재발급할 수 없는 토큰을 주고 성공이라고 답하지 않는다.
        refreshTokenStore.replace(userId, familyId, jti);
        // 이전 기기의 실시간 연결을 끊는다. 이 메서드는 DB 트랜잭션 밖이라 커밋 뒤로 미룰 필요가 없다.
        worldFacade.disconnect(userId, WsCloseReason.OTHER_DEVICE_LOGIN);
        return new LoginResult(accessToken, refreshToken);
    }
}
