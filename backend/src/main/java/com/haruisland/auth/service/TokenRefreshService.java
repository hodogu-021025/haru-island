package com.haruisland.auth.service;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.auth.repository.RefreshTokenStore.Rotation;
import com.haruisland.auth.service.RefreshTokenParser.RefreshClaims;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.Role;
import com.haruisland.common.time.AppTime;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.world.WorldFacade;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * Access Token 재발급과 로그아웃 (specs/auth.md "재발급", "로그아웃").
 *
 * <p>재발급할 때마다 Refresh Token도 바꾸고(Rotation), 같은 로그인의 예전 토큰이 다시 쓰이면 탈취로 보고 로그인 기록을 지운다(재사용 감지).
 * 비교와 바꾸기는 {@link RefreshTokenStore#rotate}가 한 번에 한다.
 *
 * <p>트랜잭션은 회원 상태를 볼 때만 쓴다 ({@link LoginAccountService}). Redis와 토큰 발급은 그 밖에서 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TokenRefreshService {

    private final RefreshTokenParser refreshTokenParser;
    private final RefreshTokenStore refreshTokenStore;
    private final LoginAccountService loginAccountService;
    private final TokenIssuer tokenIssuer;
    private final WorldFacade worldFacade;
    private final AppTime appTime;

    /**
     * 판단 순서: 토큰 서명·만료·종류(401) → 회원 상태(탈퇴 401, 정지 403) → Redis 기록 비교. 정지된 회원의 토큰을 바꾸지 않도록 회원 상태를 먼저
     * 본다.
     *
     * @throws BusinessException {@code 401 REFRESH_TOKEN_INVALID}(토큰이 틀림, 로그아웃함, 다른 기기에서 새로 로그인함, 탈퇴함), {@code 401
     *     REFRESH_TOKEN_REUSED}(예전 토큰이 다시 쓰임), {@code 403 ACCOUNT_SUSPENDED}
     */
    public RefreshResult refresh(String refreshToken) {
        RefreshClaims claims = refreshTokenParser.parse(refreshToken);
        Role role = loginAccountService.requireRefreshableAccount(claims.userId());

        String newJti = UUID.randomUUID().toString();
        Rotation rotation =
                refreshTokenStore.rotate(claims.userId(), claims.familyId(), claims.jti(), newJti, appTime.now());
        return switch (rotation.result()) {
            // 유예(GRACE)에도 지금 유효한 jti로 쿠키를 다시 준다. 바꾼 응답을 잃고 다시 보낸 브라우저가 예전 토큰을 계속 들고 있으면, 다음
            // 재발급(28분 뒤)이 재사용으로 몰려 진짜 사용자가 로그아웃되기 때문이다.
            case ROTATED, GRACE ->
                new RefreshResult(
                        tokenIssuer.issueAccessToken(claims.userId(), role, claims.familyId()),
                        tokenIssuer.issueRefreshToken(claims.userId(), claims.familyId(), rotation.jti()));
            case INVALID -> throw new BusinessException(AuthErrorCode.REFRESH_TOKEN_INVALID);
            case REUSED -> {
                // 기록은 스크립트가 이미 지웠다. 남은 실시간 연결도 끊는다 (그 연결의 Access Token은 만료까지 유효하므로).
                log.warn("Refresh Token 재사용 감지, 로그인 기록을 지움: userId={}", claims.userId());
                disconnectQuietly(claims.userId());
                throw new BusinessException(AuthErrorCode.REFRESH_TOKEN_REUSED);
            }
        };
    }

    /**
     * 로그아웃. 쿠키의 토큰이 지금 로그인의 것일 때만 기록을 지우고 실시간 연결을 끊는다. 다른 기기의 새 로그인 때문에 밀려난 기기의 토큰이면 지우지
     * 않는다 (지우면 지금 쓰는 새 기기가 로그아웃된다).
     *
     * <p>예외를 던지지 않는다: 토큰이 없거나 틀려도, Redis에 문제가 있어도 사용자는 로그아웃할 수 있어야 한다 (프론트가 로그아웃 상태로 넘어가지
     * 못하고 막히지 않게). Redis를 못 지웠으면 그 기록은 14일 뒤 만료되고, 그동안 쿠키는 브라우저에서 지워져 있다.
     */
    public void logout(String refreshToken) {
        refreshTokenParser.parseAllowingExpired(refreshToken).ifPresent(claims -> {
            boolean deleted;
            try {
                deleted = refreshTokenStore.deleteIfCurrent(claims.userId(), claims.familyId());
            } catch (DataAccessException e) {
                log.warn("로그아웃 중 로그인 기록을 지우지 못함: userId={}, cause={}", claims.userId(), e.toString());
                return;
            }
            if (deleted) {
                disconnectQuietly(claims.userId());
            }
        });
    }

    /** 실시간 연결을 끊는다. 끊기가 실패해도 로그아웃·재사용 감지의 결과(기록 삭제)는 그대로 두고 로그만 남긴다. */
    private void disconnectQuietly(Long userId) {
        try {
            worldFacade.disconnect(userId, WsCloseReason.LOGGED_OUT);
        } catch (RuntimeException e) {
            log.warn("실시간 연결을 끊지 못함: userId={}", userId, e);
        }
    }
}
