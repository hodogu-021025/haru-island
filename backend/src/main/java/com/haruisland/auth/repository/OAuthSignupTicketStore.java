package com.haruisland.auth.repository;

import com.haruisland.auth.domain.GoogleIdentity;
import com.haruisland.auth.domain.OAuthTimeouts;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

/**
 * 구글 가입 티켓. 구글 첫 로그인부터 닉네임을 입력해 가입할 때까지 구글 사용자를 기억한다 (키 {@code oauth-signup:{티켓 ID}}, 10분).
 *
 * <p>쿠키에는 추측할 수 없는 티켓 ID만 넣고 내용(구글 {@code sub}, 이메일)은 여기 둔다. 쿠키 내용은 사용자가 고칠 수 있기 때문이다.
 */
@Repository
@RequiredArgsConstructor
public class OAuthSignupTicketStore {

    private static final String KEY_PREFIX = "oauth-signup:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    /** @return 새 티켓 ID */
    public String save(GoogleIdentity identity) {
        String ticketId = UUID.randomUUID().toString();
        redisTemplate
                .opsForValue()
                .set(key(ticketId), objectMapper.writeValueAsString(identity), OAuthTimeouts.SIGNUP_TICKET);
        return ticketId;
    }

    /** 티켓이 없거나 만료됐으면 비어 있다. 닉네임 입력이 틀려도 다시 쓸 수 있게 지우지 않는다. */
    public Optional<GoogleIdentity> find(String ticketId) {
        if (ticketId == null || ticketId.isBlank()) {
            return Optional.empty();
        }
        String json = redisTemplate.opsForValue().get(key(ticketId));
        return Optional.ofNullable(json).map(value -> objectMapper.readValue(value, GoogleIdentity.class));
    }

    /** 가입·로그인이 끝나면 지운다. */
    public void delete(String ticketId) {
        redisTemplate.delete(key(ticketId));
    }

    private static String key(String ticketId) {
        return KEY_PREFIX + ticketId;
    }
}
