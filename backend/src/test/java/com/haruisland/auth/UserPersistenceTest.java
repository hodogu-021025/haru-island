package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.domain.UserStatus;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.text.Normalizer;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

/**
 * users 테이블과 User 엔티티를 실제 PostgreSQL로 확인한다.
 *
 * <p>테스트마다 끝나면 되돌리므로(@Transactional) 테스트끼리 같은 이메일·닉네임을 써도 부딪히지 않는다.
 */
@IntegrationTest
@Transactional
class UserPersistenceTest {

    private static final String HASH = "$2a$10$abcdefghijklmnopqrstuuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0";

    @Autowired
    UserRepository userRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    @DisplayName("이메일로 가입한 회원을 저장하면 이메일은 소문자로, 만든 시각은 고정한 시계로 채워진다")
    void savesEmailUser() {
        clock.fixAt(Instant.parse("2026-12-03T10:00:00Z"));

        User saved = userRepository.saveAndFlush(User.signUpWithEmail("  Minsu@Example.COM ", HASH, " 민수 "));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getEmail()).isEqualTo("minsu@example.com");
        assertThat(saved.getNickname()).isEqualTo("민수");
        assertThat(saved.getRole()).isEqualTo(Role.USER);
        assertThat(saved.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(saved.getCreatedAt()).isEqualTo(Instant.parse("2026-12-03T10:00:00Z"));
        assertThat(saved.hasPassword()).isTrue();
        assertThat(saved.displayName()).isEqualTo("민수");
    }

    @Test
    @DisplayName("비밀번호는 해시로 저장되고 passwordMatches로만 확인한다")
    void passwordIsCheckedThroughEntity() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
        User saved = userRepository.saveAndFlush(
                User.signUpWithEmail("pw@example.com", encoder.encode("correct-horse"), "비번확인"));
        User google = userRepository.saveAndFlush(User.signUpWithGoogle("구글전용"));

        String stored = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?", String.class, saved.getId());
        assertThat(stored).startsWith("$2a$").doesNotContain("correct-horse");
        assertThat(saved.passwordMatches("correct-horse", encoder)).isTrue();
        assertThat(saved.passwordMatches("wrong", encoder)).isFalse();
        assertThat(google.passwordMatches("anything", encoder)).isFalse();
    }

    @Test
    @DisplayName("구글로만 가입한 회원은 이메일·비밀번호 없이 여러 명 저장된다")
    void savesManyGoogleUsers() {
        User first = userRepository.saveAndFlush(User.signUpWithGoogle("구글하나"));
        User second = userRepository.saveAndFlush(User.signUpWithGoogle("구글둘"));

        assertThat(first.getEmail()).isNull();
        assertThat(second.getEmail()).isNull();
        assertThat(first.hasPassword()).isFalse();
    }

    @Test
    @DisplayName("입력한 모양이 달라도 같은 이메일은 찾고, 다시 가입할 수 없다")
    void emailIsNormalizedForLookupAndUniqueness() {
        userRepository.saveAndFlush(User.signUpWithEmail("minsu@example.com", HASH, "민수"));

        assertThat(userRepository.findByEmail(" MINSU@example.com ")).isPresent();
        assertThat(userRepository.existsByEmail("Minsu@Example.com")).isTrue();
        assertThatThrownBy(() -> userRepository.saveAndFlush(User.signUpWithEmail("MINSU@EXAMPLE.COM", HASH, "다른사람")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("닉네임은 대소문자를 무시하고 중복을 막지만, 화면에는 입력한 모양 그대로 보인다")
    void nicknameIsUniqueIgnoringCase() {
        User saved = userRepository.saveAndFlush(User.signUpWithGoogle("Minsu"));

        assertThat(saved.getNickname()).isEqualTo("Minsu");
        assertThat(userRepository.existsByNickname("minsu")).isTrue();
        assertThat(userRepository.findByNickname(" MINSU ")).map(User::getId).contains(saved.getId());
        assertThatThrownBy(() -> userRepository.saveAndFlush(User.signUpWithGoogle("minsu")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("내부 표현이 다른 같은 한글 닉네임(NFD)도 같은 닉네임으로 막는다")
    void nicknameIsUnicodeNormalized() {
        userRepository.saveAndFlush(User.signUpWithGoogle("하루"));
        String decomposed = Normalizer.normalize("하루", Normalizer.Form.NFD);
        assertThat(decomposed).isNotEqualTo("하루");

        assertThat(userRepository.existsByNickname(decomposed)).isTrue();
        assertThatThrownBy(() -> userRepository.saveAndFlush(User.signUpWithGoogle(decomposed)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("탈퇴한 회원은 화면에 '탈퇴한 사용자'로 보인다")
    void withdrawnUserDisplayName() {
        Long id = insert("NULL, NULL, NULL, 'USER', 'WITHDRAWN', NULL, now()");

        User withdrawn = userRepository.findById(id).orElseThrow();

        assertThat(withdrawn.getNickname()).isNull();
        assertThat(withdrawn.displayName()).isEqualTo(User.WITHDRAWN_DISPLAY_NAME);
    }

    static Stream<Arguments> invalidRows() {
        return Stream.of(
                Arguments.of("이메일만 있고 비밀번호가 없음", "'a@b.com', NULL, '닉네임', 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of("비밀번호만 있고 이메일이 없음", "NULL, 'hash', '닉네임', 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of("정규화하지 않은 이메일", "'A@b.com', 'hash', '닉네임', 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of("앞뒤 공백이 있는 닉네임", "NULL, NULL, ' 닉네임', 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of(
                        "NFC로 정규화하지 않은 닉네임",
                        "NULL, NULL, '" + Normalizer.normalize("하루", Normalizer.Form.NFD)
                                + "', 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of("한 글자 닉네임", "NULL, NULL, '가', 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of("특수문자가 든 닉네임", "NULL, NULL, '하루!', 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of("가운데 공백이 든 닉네임", "NULL, NULL, '하루 섬', 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of("자모만 있는 닉네임", "NULL, NULL, 'ㅎㅎ', 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of("이모지가 든 닉네임", "NULL, NULL, '하루😀', 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of("탈퇴가 아닌데 닉네임이 없음", "NULL, NULL, NULL, 'USER', 'ACTIVE', NULL, NULL"),
                Arguments.of("탈퇴했는데 닉네임이 남아 있음", "NULL, NULL, '닉네임', 'USER', 'WITHDRAWN', NULL, now()"),
                Arguments.of("탈퇴했는데 탈퇴 시각이 없음", "NULL, NULL, NULL, 'USER', 'WITHDRAWN', NULL, NULL"),
                Arguments.of("탈퇴했는데 이메일·비밀번호가 남아 있음", "'a@b.com', 'hash', NULL, 'USER', 'WITHDRAWN', NULL, now()"),
                Arguments.of("탈퇴가 아닌데 탈퇴 시각이 있음", "NULL, NULL, '닉네임', 'USER', 'ACTIVE', NULL, now()"),
                Arguments.of("탈퇴했는데 정지 기한이 남아 있음", "NULL, NULL, NULL, 'USER', 'WITHDRAWN', now(), now()"),
                Arguments.of("정지가 아닌데 정지 기한이 있음", "NULL, NULL, '닉네임', 'USER', 'ACTIVE', now(), NULL"),
                Arguments.of("정해지지 않은 권한", "NULL, NULL, '닉네임', 'OWNER', 'ACTIVE', NULL, NULL"),
                Arguments.of("정해지지 않은 상태", "NULL, NULL, '닉네임', 'USER', 'DELETED', NULL, NULL"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRows")
    @DisplayName("잘못된 상태의 행은 DB 제약이 막는다")
    void databaseRejectsInvalidRows(String reason, String values) {
        assertThatThrownBy(() -> insert(values)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("정지 상태는 기한이 있어도, 없어도(기한 없는 정지) 저장된다")
    void suspendedRowsAreAllowed() {
        insert("NULL, NULL, '정지하나', 'USER', 'SUSPENDED', now(), NULL");
        insert("NULL, NULL, '정지둘', 'USER', 'SUSPENDED', NULL, NULL");
    }

    /** 엔티티를 거치지 않고 SQL로 직접 넣는다. 엔티티는 잘못된 상태를 만들 수 없어서, DB 제약은 이렇게 확인한다. */
    private Long insert(String emailPasswordNicknameRoleStatusSuspendedWithdrawn) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (email, password_hash, nickname, role, status, suspended_until, withdrawn_at,"
                        + " created_at, updated_at) VALUES (" + emailPasswordNicknameRoleStatusSuspendedWithdrawn
                        + ", now(), now()) RETURNING id",
                Long.class);
    }
}
