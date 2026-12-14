package com.haruisland.common.security;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.time.AppTime;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import java.util.Date;
import org.springframework.stereotype.Component;

/**
 * Access Token의 서명·만료·형식을 확인한다. REST 필터와 WebSocket 연결 인증이 같이 쓴다.
 *
 * <p>만료와 그 밖의 오류를 구분해서 알려 준다. 프론트는 만료일 때만 재발급을 시도하기 때문이다.
 */
@Component
public class AccessTokenVerifier {

    private final JwtParser parser;

    public AccessTokenVerifier(JwtProperties properties, AppTime appTime) {
        this.parser = Jwts.parser()
                .verifyWith(properties.signingKey())
                // 만료를 앱의 시계로 판단한다 (테스트에서 시각을 고정할 수 있게).
                .clock(() -> Date.from(appTime.now()))
                .require(JwtClaims.TYPE, JwtClaims.TYPE_ACCESS)
                .build();
    }

    /**
     * @throws BusinessException 만료면 {@link SecurityErrorCode#ACCESS_TOKEN_EXPIRED}, 서명·형식 오류나 Access Token이
     *     아닌 토큰이면 {@link SecurityErrorCode#ACCESS_TOKEN_INVALID}
     */
    public AccessToken verify(String token) {
        try {
            Claims claims = parser.parseSignedClaims(token).getPayload();
            String role = claims.get(JwtClaims.ROLE, String.class);
            String familyId = claims.get(JwtClaims.FAMILY_ID, String.class);
            Date issuedAt = claims.getIssuedAt();
            Date expiresAt = claims.getExpiration();
            // 만료 시각이 없는 토큰은 영원히 유효하므로, 서명이 맞아도 받지 않는다.
            if (claims.getSubject() == null
                    || role == null
                    || familyId == null
                    || issuedAt == null
                    || expiresAt == null) {
                throw invalid();
            }
            return new AccessToken(
                    Long.parseLong(claims.getSubject()),
                    Role.valueOf(role),
                    familyId,
                    issuedAt.toInstant(),
                    expiresAt.toInstant());
        } catch (ExpiredJwtException e) {
            // 만료 검사가 종류 검사보다 먼저라서, 만료된 Refresh Token이 여기로 온다. 재발급으로 풀리는 경우가 아니므로 구분한다.
            boolean accessToken = JwtClaims.TYPE_ACCESS.equals(e.getClaims().get(JwtClaims.TYPE));
            throw accessToken ? new BusinessException(SecurityErrorCode.ACCESS_TOKEN_EXPIRED) : invalid();
        } catch (JwtException | IllegalArgumentException e) {
            // 서명이 틀렸거나, 서명이 맞아도 값의 모양이 다르면(숫자가 아닌 회원 번호, 없는 권한) 우리가 발급한 Access Token이 아니다.
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(SecurityErrorCode.ACCESS_TOKEN_INVALID);
    }
}
