package com.haruisland.support;

import java.util.Set;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 테스트 사이에 호출 횟수를 지운다. DB는 테스트마다 되돌리지만 Redis의 횟수({@code rate:{이름}:...})는 남아서, 같은 회원으로 여러 번 만드는
 * 테스트가 모이면 한도에 걸린다.
 */
public final class RateLimitReset {

    private RateLimitReset() {}

    /** 이름마다 {@code rate:{이름}:*} 키를 지운다. */
    public static void clear(StringRedisTemplate redisTemplate, String... names) {
        for (String name : names) {
            Set<String> keys = redisTemplate.keys("rate:" + name + ":*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
        }
    }
}
