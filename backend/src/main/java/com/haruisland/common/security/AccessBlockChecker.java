package com.haruisland.common.security;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.time.AppTime;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 서명이 맞는 Access Token이라도 막아야 하는 경우를 확인한다: 정지된 계정, 강제 로그아웃(권한 회수·탈퇴) 전에 발급된 토큰.
 *
 * <p>Access Token은 만료될 때까지(30분) 유효해서, 이 확인이 없으면 정지나 권한 회수가 최대 30분 늦게 적용된다. 두 키를 MGET 한 번으로 읽어
 * 요청마다 Redis 왕복을 한 번만 한다.
 *
 * <p>Redis에 문제가 생겨 읽지 못하면 <b>막지 않고 통과</b>시킨다 (호출 횟수 제한과 같은 방향). 막으면 Redis 장애가 곧 전체 서비스 장애가
 * 된다. 대신 장애 동안에는 정지된 사람이 남은 토큰으로 최대 30분 더 쓸 수 있다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccessBlockChecker {

    private final StringRedisTemplate redisTemplate;
    private final AppTime appTime;

    /**
     * @throws AccountSuspendedException 정지된 계정
     * @throws BusinessException 강제 로그아웃 전에 발급된 토큰이면 {@link SecurityErrorCode#ACCESS_TOKEN_INVALID}
     */
    public void check(AccessToken token) {
        List<String> values;
        try {
            values = redisTemplate
                    .opsForValue()
                    .multiGet(List.of(
                            SecurityRedisKeys.suspended(token.userId()),
                            SecurityRedisKeys.tokenRevokedBefore(token.userId())));
        } catch (DataAccessException e) {
            // Redis 장애 동안에는 요청마다 찍히므로 스택은 남기지 않는다.
            log.warn("정지·강제 로그아웃 확인 실패, 통과시킴: {}", e.toString());
            return;
        }
        if (values == null) {
            return;
        }
        String suspended = values.get(0);
        if (suspended != null) {
            Instant until = parseInstantOrNull(suspended);
            // 기한이 지난 표시는 곧 사라질 흔적이다. 로그인이 정지를 푸는 기준(기한 <= 지금)과 같게 봐서, 막 풀린 회원이 막히지 않게 한다.
            if (until == null || until.isAfter(appTime.now())) {
                throw new AccountSuspendedException(until);
            }
        }
        String revokedBefore = values.get(1);
        if (revokedBefore != null && isRevoked(token.issuedAt().getEpochSecond(), revokedBefore)) {
            throw new BusinessException(SecurityErrorCode.ACCESS_TOKEN_INVALID);
        }
    }

    /** 기한 없는 정지처럼 값이 시각이 아니면 null (문구에서 기한을 뺀다). 키가 있다는 것만으로 정지다. */
    private static Instant parseInstantOrNull(String value) {
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * 발급 시각이 강제 로그아웃 시각 이하면 막는다. 둘 다 초 단위라, 강제 로그아웃과 같은 초에 다시 로그인한 토큰도 한 번 막힌다 (다시 로그인하면
     * 된다). 값이 숫자가 아니면 막는다: 키가 있다는 것은 누군가 이 회원의 토큰을 막으려 했다는 뜻이다.
     */
    private static boolean isRevoked(long issuedAt, String revokedBefore) {
        try {
            return issuedAt <= Long.parseLong(revokedBefore);
        } catch (NumberFormatException e) {
            log.warn("강제 로그아웃 시각이 숫자가 아님, 토큰을 막음");
            return true;
        }
    }
}
