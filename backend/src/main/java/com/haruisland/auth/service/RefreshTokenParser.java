package com.haruisland.auth.service;

import com.haruisland.auth.domain.AuthErrorCode;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.JwtClaims;
import com.haruisland.common.security.JwtProperties;
import com.haruisland.common.time.AppTime;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import java.util.Date;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Refresh Token(쿠키)의 서명·만료·종류를 확인하고 회원 번호·familyId·jti를 꺼낸다. 발급은 {@link TokenIssuer}.
 *
 * <p>Access Token과 같은 키로 서명하므로 종류({@code type=refresh})를 꼭 확인한다. 확인하지 않으면 Access Token을 쿠키에 넣어 재발급할 수 있다.
 */
@Component
public class RefreshTokenParser {

    private final JwtParser parser;

    public RefreshTokenParser(JwtProperties properties, AppTime appTime) {
        this.parser = Jwts.parser()
                .verifyWith(properties.signingKey())
                // 만료를 앱의 시계로 판단한다 (테스트에서 시각을 고정할 수 있게).
                .clock(() -> Date.from(appTime.now()))
                .build();
    }

    /** 재발급용. 없거나, 서명·형식이 틀렸거나, 만료됐거나, Refresh Token이 아니면 {@code 401 REFRESH_TOKEN_INVALID}. */
    public RefreshClaims parse(String token) {
        if (token == null || token.isBlank()) {
            throw invalid();
        }
        try {
            return toClaims(parser.parseSignedClaims(token).getPayload()).orElseThrow(RefreshTokenParser::invalid);
        } catch (JwtException | IllegalArgumentException e) {
            throw invalid();
        }
    }

    /**
     * 로그아웃용. 서명이 맞으면 <b>만료된 토큰도</b> 꺼낸다: 만료된 쿠키로도 지금 로그인 기록을 지울 수 있어야 한다 (그사이 Redis 기록이 남아
     * 있을 수 있음). 없거나 서명·형식이 틀리면 비어 있다.
     */
    public Optional<RefreshClaims> parseAllowingExpired(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            return toClaims(parser.parseSignedClaims(token).getPayload());
        } catch (ExpiredJwtException e) {
            return toClaims(e.getClaims());
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static Optional<RefreshClaims> toClaims(Claims claims) {
        String familyId = claims.get(JwtClaims.FAMILY_ID, String.class);
        if (!JwtClaims.TYPE_REFRESH.equals(claims.get(JwtClaims.TYPE))
                || claims.getSubject() == null
                || familyId == null
                || claims.getId() == null
                || claims.getExpiration() == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new RefreshClaims(Long.parseLong(claims.getSubject()), familyId, claims.getId()));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(AuthErrorCode.REFRESH_TOKEN_INVALID);
    }

    /**
     * Refresh Token에서 꺼낸 값.
     *
     * @param familyId 로그인 한 번에 하나. Redis 기록과 같아야 지금 로그인의 토큰이다
     * @param jti 이 토큰의 번호. 재발급할 때마다 바뀐다
     */
    public record RefreshClaims(long userId, String familyId, String jti) {}
}
