package com.haruisland.support;

import java.util.Collection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 실제로 커밋한 회원을 테스트가 끝난 뒤 지운다. 가입 이벤트가 함께 만드는 내 섬·지갑과 가진 아이템, 연결된 구글 계정, 로그인 기록(Redis)까지 지운다.
 *
 * <p>회원이 그 밖의 기록(일정, 채팅 등)을 남기는 테스트는 그 행을 먼저 직접 지운다.
 */
public final class TestUsers {

    private TestUsers() {}

    public static void delete(JdbcTemplate jdbcTemplate, StringRedisTemplate redisTemplate, Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return;
        }
        Long[] ids = userIds.toArray(Long[]::new);
        String in = String.join(",", userIds.stream().map(id -> "?").toList());
        jdbcTemplate.update("DELETE FROM social_accounts WHERE user_id IN (" + in + ")", (Object[]) ids);
        jdbcTemplate.update("DELETE FROM user_items WHERE user_id IN (" + in + ")", (Object[]) ids);
        jdbcTemplate.update("DELETE FROM wallets WHERE user_id IN (" + in + ")", (Object[]) ids);
        jdbcTemplate.update("DELETE FROM island_members WHERE user_id IN (" + in + ")", (Object[]) ids);
        jdbcTemplate.update("DELETE FROM islands WHERE owner_id IN (" + in + ")", (Object[]) ids);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (" + in + ")", (Object[]) ids);
        redisTemplate.delete(userIds.stream().map(id -> "refresh:" + id).toList());
    }

    /** 상점에서 뽑아 가진 것과 같게 만든다. 이름은 캐릭터·펫 모델 이름 (예: character-robot). */
    public static void ownAvatarItems(JdbcTemplate jdbcTemplate, long userId, String... modelNames) {
        for (String modelName : modelNames) {
            int added = jdbcTemplate.update(
                    "INSERT INTO user_items (user_id, item_id, created_at, updated_at)"
                            + " SELECT ?, id, now(), now() FROM items WHERE asset_key = ?",
                    userId,
                    modelName);
            if (added != 1) {
                throw new IllegalArgumentException("뽑기 아이템이 아닌 이름: " + modelName);
            }
        }
    }

    /** 닉네임이 이 글자로 시작하는 회원 번호. 테스트 클래스마다 다른 닉네임 앞 글자를 쓴다. */
    public static java.util.List<Long> idsByNicknamePrefix(JdbcTemplate jdbcTemplate, String prefix) {
        return jdbcTemplate.queryForList("SELECT id FROM users WHERE nickname LIKE ?", Long.class, prefix + "%");
    }
}
