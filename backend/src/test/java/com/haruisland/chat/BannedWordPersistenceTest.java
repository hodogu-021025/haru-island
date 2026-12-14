package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.chat.domain.BannedWord;
import com.haruisland.chat.repository.BannedWordRepository;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * banned_words 테이블과 BannedWord 엔티티를 실제 PostgreSQL로 확인한다.
 *
 * <p>테스트마다 끝나면 되돌린다(@Transactional). 관리자는 SQL로 직접 만든다. Java의 {@link BannedWord#normalize}와 DB의 CHECK가
 * 같은 모양을 요구하는지 여기서 묶는다.
 */
@IntegrationTest
@Transactional
class BannedWordPersistenceTest {

    @Autowired
    BannedWordRepository bannedWordRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    EntityManager entityManager;

    Long adminId;

    @BeforeEach
    void createAdmin() {
        adminId = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES ('금칙어관리자', 'ADMIN', 'ACTIVE', now(), now()) RETURNING id",
                Long.class);
    }

    @Test
    @DisplayName("register로 만든 값은 소문자·공백 없는 모양으로 저장되고, 같은 모양으로 물으면 찾힌다")
    void savesNormalizedWord() {
        BannedWord saved = bannedWordRepository.saveAndFlush(BannedWord.register("  TestBadWord ", adminId));
        entityManager.clear();
        BannedWord found = bannedWordRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getWord()).isEqualTo("testbadword");
        assertThat(found.getCreatedBy()).isEqualTo(adminId);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(bannedWordRepository.existsByWord(BannedWord.normalize("TESTBADWORD  ")))
                .isTrue();
    }

    @Test
    @DisplayName("한글, 가운데 공백, 50자는 저장된다")
    void acceptsValidWords() {
        insert("테스트 나쁜 말");
        insert("가".repeat(BannedWord.WORD_MAX_LENGTH));
    }

    static Stream<Arguments> invalidWords() {
        return Stream.of(
                Arguments.of("대문자가 섞임", "TestBadWord"),
                Arguments.of("앞에 공백", " testbadword"),
                Arguments.of("뒤에 공백", "testbadword "),
                Arguments.of("빈 값", ""),
                Arguments.of("51자", "가".repeat(BannedWord.WORD_MAX_LENGTH + 1)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidWords")
    @DisplayName("잘못된 모양의 금칙어는 DB 제약이 막는다")
    void databaseRejectsInvalidWords(String reason, String word) {
        assertThatThrownBy(() -> insert(word)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("같은 말을 두 번 넣을 수 없다")
    void wordIsUnique() {
        insert("testbadword");

        assertThatThrownBy(() -> insert("testbadword")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("마이그레이션으로 넣는 기본 금칙어는 등록한 관리자가 없어도 들어간다")
    void defaultWordHasNoAdmin() {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO banned_words (word, created_by, created_at, updated_at)"
                        + " VALUES ('testdefaultword', NULL, now(), now()) RETURNING id",
                Long.class);

        BannedWord found = bannedWordRepository.findById(id).orElseThrow();

        assertThat(found.getWord()).isEqualTo("testdefaultword");
        assertThat(found.getCreatedBy()).isNull();
    }

    @Test
    @DisplayName("없는 회원을 등록한 관리자로 둘 수 없다")
    void adminMustExist() {
        assertThatThrownBy(
                        () -> jdbcTemplate.update("INSERT INTO banned_words (word, created_by, created_at, updated_at)"
                                + " VALUES ('testbadword', -1, now(), now())"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 엔티티를 거치지 않고 SQL로 직접 넣는다. 엔티티는 잘못된 모양을 만들지 못해서, DB 제약은 이렇게 확인한다. */
    private void insert(String word) {
        jdbcTemplate.update(
                "INSERT INTO banned_words (word, created_by, created_at, updated_at) VALUES (?, ?, now(), now())",
                word,
                adminId);
    }
}
