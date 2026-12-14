package com.haruisland.auth.service;

import com.haruisland.common.security.JwtClaims;
import com.haruisland.common.security.JwtProperties;
import com.haruisland.common.security.Role;
import com.haruisland.common.time.AppTime;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * Access Token과 Refresh Token을 만든다 (HS256). 검증은 {@link com.haruisland.common.security.AccessTokenVerifier}가 한다.
 *
 * <p>토큰에는 닉네임 같은 바뀔 수 있는 정보를 넣지 않는다. 발급한 뒤 바뀌어도 토큰은 만료될 때까지 그대로이기 때문이다.
 */
@Component
public class TokenIssuer {

    private final SecretKey signingKey;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;
    private final AppTime appTime;

    public TokenIssuer(JwtProperties properties, AppTime appTime) {
        this.signingKey = properties.signingKey();
        this.accessTokenTtl = properties.accessTokenTtl();
        this.refreshTokenTtl = properties.refreshTokenTtl();
        this.appTime = appTime;
    }

    public IssuedToken issueAccessToken(long userId, Role role, String familyId) {
        return issue(
                Jwts.builder()
                        .claim(JwtClaims.TYPE, JwtClaims.TYPE_ACCESS)
                        .claim(JwtClaims.ROLE, role.name())
                        .claim(JwtClaims.FAMILY_ID, familyId),
                userId,
                accessTokenTtl);
    }

    /**
     * @param jti 이 Refresh Token의 번호. 재발급할 때마다 바뀌고, Redis에 저장한 값과 비교한다
     */
    public IssuedToken issueRefreshToken(long userId, String familyId, String jti) {
        return issue(
                Jwts.builder()
                        .claim(JwtClaims.TYPE, JwtClaims.TYPE_REFRESH)
                        .claim(JwtClaims.FAMILY_ID, familyId)
                        .id(jti),
                userId,
                refreshTokenTtl);
    }

    private IssuedToken issue(JwtBuilder builder, long userId, Duration ttl) {
        // JWT의 시각은 초 단위라, 응답으로 주는 만료 시각이 토큰 안의 값과 같도록 여기서 초로 자른다.
        Instant issuedAt = appTime.now().truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt = issuedAt.plus(ttl);
        String token = builder.subject(String.valueOf(userId))
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
        return new IssuedToken(token, expiresAt);
    }
}
