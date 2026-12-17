package com.haruisland.support;

import com.haruisland.chat.service.BannedWordFilter;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 테스트 동안만 금칙어를 넣는다. 금칙어 목록은 메모리에 있어서 넣고 지운 뒤 다시 읽게 한다.
 *
 * <p>예: {@code TestBannedWords.with(jdbcTemplate, filter, "nogood", () -> { ... })}
 *
 * <p>관리자 없이 넣는다(기본 금칙어처럼 {@code created_by}가 NULL). 끝나면 실패해도 지우고 목록을 다시 읽어, 다른 테스트의 닉네임·채팅에
 * 남지 않게 한다.
 */
public final class TestBannedWords {

    private TestBannedWords() {}

    @FunctionalInterface
    public interface Body {
        void run() throws Exception;
    }

    /** @param word 저장할 모양 그대로 (앞뒤 공백 없는 소문자) */
    public static void with(JdbcTemplate jdbcTemplate, BannedWordFilter filter, String word, Body body)
            throws Exception {
        jdbcTemplate.update("INSERT INTO banned_words (word, created_at, updated_at) VALUES (?, now(), now())", word);
        filter.reload();
        try {
            body.run();
        } finally {
            jdbcTemplate.update("DELETE FROM banned_words WHERE word = ? AND created_by IS NULL", word);
            filter.reload();
        }
    }
}
