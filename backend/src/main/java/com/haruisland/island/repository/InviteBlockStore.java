package com.haruisland.island.repository;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * 받은 초대를 차단한 표시 {@code invite:block:{islandId}:{userId}} (specs/island.md "초대 차단"). 차단한 사람은 그 섬의 닉네임 초대를
 * {@link #DURATION} 동안 받지 않는다. 표시는 TTL로 저절로 사라진다 (운영 Redis가 {@code noeviction}이라 TTL 없는 키는 쌓이기만 함).
 *
 * <p>Redis에 문제가 생기면 호출 제한과 같이 막지 않고 넘어간다: 차단을 쓰지 못하면 로그만 남기고, 읽지 못하면 차단하지 않은 것으로 본다. 차단은
 * 보조 장치라, Redis 장애로 초대 보내기·거절까지 실패하지 않게 한다.
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class InviteBlockStore {

    /** 차단이 이어지는 시간. */
    public static final Duration DURATION = Duration.ofHours(24);

    private static final String BLOCKED = "1";

    private final StringRedisTemplate redisTemplate;

    /** 그 사람이 그 섬의 초대를 {@link #DURATION} 동안 받지 않게 한다. 이미 차단 중이면 기간을 다시 센다. */
    public void block(long islandId, long userId) {
        try {
            redisTemplate.opsForValue().set(key(islandId, userId), BLOCKED, DURATION);
        } catch (DataAccessException e) {
            log.warn("초대 차단 표시 쓰기 실패: islandId={}, userId={}, cause={}", islandId, userId, e.toString());
        }
    }

    /** 그 사람이 그 섬의 초대를 차단했는지. Redis를 읽지 못하면 false. */
    public boolean isBlocked(long islandId, long userId) {
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(key(islandId, userId)));
        } catch (DataAccessException e) {
            log.warn("초대 차단 표시 읽기 실패, 차단하지 않은 것으로 봄: islandId={}, userId={}, cause={}", islandId, userId, e.toString());
            return false;
        }
    }

    static String key(long islandId, long userId) {
        return "invite:block:" + islandId + ":" + userId;
    }
}
