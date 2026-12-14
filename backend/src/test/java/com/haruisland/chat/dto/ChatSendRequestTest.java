package com.haruisland.chat.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.chat.domain.ChatMessage;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 보낼 내용의 형식 검사를 확인한다 (specs/chat.md).
 *
 * <p>앱을 띄우지 않고 검사기만 직접 돌린다. 길이를 세는 기준(앞뒤 공백 제외, 이모지 한 글자)이 DB의 {@code VARCHAR(200)}과 같은지,
 * 저장할 수 없는 제어 문자를 미리 막는지 본다.
 */
class ChatSendRequestTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    private static final int MAX = ChatMessage.CONTENT_MAX_LENGTH;
    private static final String BAD_CONTENT = "채팅 메시지는 " + MAX + "자 이하여야 하고, 보이지 않는 문자는 쓸 수 없습니다";
    private static final String BLANK = "보낼 내용을 입력해 주세요";

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    private static List<String> violations(String content) {
        return VALIDATOR.validate(new ChatSendRequest(content)).stream()
                .map(ConstraintViolation::getMessage)
                .toList();
    }

    @Test
    @DisplayName("평범한 메시지는 통과한다")
    void acceptsOrdinaryMessage() {
        assertThat(violations("안녕하세요")).isEmpty();
    }

    @Test
    @DisplayName("딱 200자는 통과하고 201자는 거부한다")
    void checksMaxLength() {
        assertThat(violations("가".repeat(MAX))).isEmpty();
        assertThat(violations("가".repeat(MAX + 1))).containsExactly(BAD_CONTENT);
    }

    @Test
    @DisplayName("앞뒤 공백은 빼고 센다: 공백까지 204자여도 알맹이가 200자면 통과한다")
    void ignoresSurroundingSpaces() {
        assertThat(violations("  " + "가".repeat(MAX) + "  ")).isEmpty();
    }

    @Test
    @DisplayName("이모지는 한 글자로 센다 (UTF-16 단위로 세면 200개가 400이 되어 잘못 막힌다)")
    void countsEmojiAsOneCharacter() {
        assertThat(violations("😀".repeat(MAX))).isEmpty();
        assertThat(violations("😀".repeat(MAX + 1))).containsExactly(BAD_CONTENT);
    }

    @Test
    @DisplayName("줄바꿈과 탭은 받는다 (말풍선은 여러 줄로 보여도 된다)")
    void allowsLineBreaksAndTabs() {
        assertThat(violations("첫 줄\n둘째 줄")).isEmpty();
        assertThat(violations("가\t나")).isEmpty();
    }

    @Test
    @DisplayName("NUL 같은 제어 문자는 거부한다 (PostgreSQL이 저장하지 못해 500이 되는 것을 400으로 막는다)")
    void rejectsControlCharacters() {
        assertThat(violations("null\0byte")).containsExactly(BAD_CONTENT);
        assertThat(violations("백\bspace")).containsExactly(BAD_CONTENT);
    }

    @Test
    @DisplayName("빈 값·공백만·없음은 '내용을 입력해 주세요'로 거부한다")
    void rejectsEmptyContent() {
        assertThat(violations("")).containsExactly(BLANK);
        assertThat(violations("   ")).containsExactly(BLANK);
        assertThat(violations(null)).containsExactly(BLANK);
    }
}
