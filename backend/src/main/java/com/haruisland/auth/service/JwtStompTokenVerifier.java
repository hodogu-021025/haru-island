package com.haruisland.auth.service;

import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AccessBlockChecker;
import com.haruisland.common.security.AccessToken;
import com.haruisland.common.security.AccessTokenVerifier;
import com.haruisland.common.security.AccountSuspendedException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.SecurityErrorCode;
import com.haruisland.common.websocket.StompConnectRejectedException;
import com.haruisland.common.websocket.StompTokenVerifier;
import com.haruisland.common.websocket.WsCloseReason;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * STOMP CONNECT의 Access Token을 확인한다 (specs/world.md의 연결 인증).
 *
 * <p>REST 필터와 같은 검증({@link AccessTokenVerifier}, {@link AccessBlockChecker})에 하나를 더한다: 토큰의 familyId가 지금 로그인의
 * familyId와 같은지. 이 확인이 없으면 밀려난 기기가 남은 Access Token(최대 30분)으로 다시 CONNECT해서 지금 쓰는 기기의 연결을 끊을 수 있다.
 * 지금 familyId는 로그인 기능의 Refresh Token 저장소에 있어서, 검증기를 common이 아니라 여기 둔다.
 *
 * <p>거부 사유는 REST의 에러 코드가 아니라 WebSocket의 사유({@link WsCloseReason})로 바꿔 던진다. 프론트는 이 사유로 재발급할지, 로그인 화면으로
 * 갈지 정한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtStompTokenVerifier implements StompTokenVerifier {

    private final AccessTokenVerifier accessTokenVerifier;
    private final RefreshTokenStore refreshTokenStore;
    private final AccessBlockChecker accessBlockChecker;

    /**
     * 정지·강제 로그아웃 확인을 familyId 확인보다 먼저 한다. 정지와 강제 로그아웃은 로그인 기록({@code refresh:{userId}})을 지우므로, familyId를
     * 먼저 보면 모두 TOKEN_EXPIRED가 되어 프론트가 재발급부터 시도한다 (정지 안내 없이 로그인 화면으로 가게 된다).
     */
    @Override
    public VerifiedToken verify(String accessToken) {
        AccessToken token = verifySignature(accessToken);
        requireNotBlocked(token);
        requireCurrentLogin(token);
        return new VerifiedToken(new AuthUser(token.userId(), token.role()), token.expiresAt());
    }

    /** 만료면 TOKEN_EXPIRED(프론트가 재발급 후 다시 연결), 위조·형식 오류·Refresh Token이면 TOKEN_INVALID. */
    private AccessToken verifySignature(String accessToken) {
        try {
            return accessTokenVerifier.verify(accessToken);
        } catch (BusinessException e) {
            throw reject(
                    e.getErrorCode() == SecurityErrorCode.ACCESS_TOKEN_EXPIRED
                            ? WsCloseReason.TOKEN_EXPIRED
                            : WsCloseReason.TOKEN_INVALID);
        }
    }

    /**
     * 예전 로그인의 토큰이면 TOKEN_EXPIRED. 프론트가 재발급을 시도해서, 같은 브라우저에서 다시 로그인한 경우면 새 토큰으로 붙고 밀려난 기기면
     * 재발급이 401이라 로그인 화면으로 간다.
     *
     * <p>Redis를 읽지 못하면 막지 않고 통과시킨다 ({@link AccessBlockChecker}와 같은 방향). 막으면 Redis 장애가 곧 실시간 기능 전체의 장애가
     * 된다. 대신 장애 동안에는 밀려난 기기가 남은 토큰으로 다시 연결할 수 있다 (로그인·재발급도 Redis가 필요해서 그동안 새 토큰은 나오지 않는다).
     */
    private void requireCurrentLogin(AccessToken token) {
        String currentFamilyId;
        try {
            currentFamilyId = refreshTokenStore.currentFamilyId(token.userId());
        } catch (DataAccessException e) {
            // Redis 장애 동안에는 연결마다 찍히므로 스택은 남기지 않는다.
            log.warn("WebSocket 연결의 로그인 확인 실패, 통과시킴: {}", e.toString());
            return;
        }
        if (!token.familyId().equals(currentFamilyId)) {
            throw reject(WsCloseReason.TOKEN_EXPIRED);
        }
    }

    /** 정지된 계정이면 ACCOUNT_SUSPENDED, 강제 로그아웃(권한 회수·탈퇴) 전에 발급된 토큰이면 TOKEN_INVALID. */
    private void requireNotBlocked(AccessToken token) {
        try {
            accessBlockChecker.check(token);
        } catch (AccountSuspendedException e) {
            // AccountSuspendedException도 BusinessException이라 먼저 잡는다.
            throw reject(WsCloseReason.ACCOUNT_SUSPENDED);
        } catch (BusinessException e) {
            throw reject(WsCloseReason.TOKEN_INVALID);
        }
    }

    private static StompConnectRejectedException reject(WsCloseReason reason) {
        return new StompConnectRejectedException(reason);
    }
}
