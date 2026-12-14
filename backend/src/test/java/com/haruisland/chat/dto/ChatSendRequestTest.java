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
 * 저장할 수 없는 제어 문자와 빈 말풍선이 되는 글, 글자 방향을 바꾸는 문자를 미리 막는지 본다.
 */
class ChatSendRequestTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    private static final int MAX = ChatMessage.CONTENT_MAX_LENGTH;
    private static final String BAD_CONTENT = "채팅 메시지는 " + MAX + "자 이하여야 하고, 보이지 않는 문자는 쓸 수 없습니다";
    private static final String BLANK = "보낼 내용을 입력해 주세요";

    /** 글자 방향을 바꾸는 문자 전부: U+202A~U+202E, U+2066~U+2069. */
    private static final List<Integer> DIRECTION_CONTROLS =
            List.of(0x202A, 0x202B, 0x202C, 0x202D, 0x202E, 0x2066, 0x2067, 0x2068, 0x2069);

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
        // 전각 공백(U+3000)은 @NotBlank가 공백으로 본다
        assertThat(violations("\u3000")).containsExactly(BLANK);
    }

    @Test
    @DisplayName("보이지 않는 글자만 있는 메시지는 거부한다 (@NotBlank와 strip을 통과해 빈 말풍선으로 저장된다)")
    void rejectsInvisibleOnlyContent() {
        // 폭 없는 공백
        assertThat(violations("\u200B")).containsExactly(BAD_CONTENT);
        // 줄바꿈 없는 공백
        assertThat(violations("\u00A0")).containsExactly(BAD_CONTENT);
        // 한글 채움 문자: 글자로 분류되지만 아무것도 그리지 않는다
        assertThat(violations("\u3164")).containsExactly(BAD_CONTENT);
        // 여러 가지를 섞고 앞뒤에 보통 공백을 붙여도 같다
        assertThat(violations("  \u00A0\u200B\uFEFF  ")).containsExactly(BAD_CONTENT);
    }

    @Test
    @DisplayName("보이는 글자 사이에 섞인 보이지 않는 글자는 받는다 (이어 붙인 이모지에 들어 있다)")
    void allowsInvisibleBetweenVisible() {
        assertThat(violations("안녕\u00A0하세요")).isEmpty();
        // 가족 이모지: 사람 이모지 셋을 폭 없는 문자(U+200D)로 이어 붙인 것
        assertThat(violations("👨\u200D👩\u200D👧")).isEmpty();
    }

    @Test
    @DisplayName("글자 방향을 바꾸는 문자는 어디에 있든 거부한다 (뒤의 글자를 뒤집어 보이게 한다)")
    void rejectsDirectionControls() {
        for (int codePoint : DIRECTION_CONTROLS) {
            String mark = Character.toString(codePoint);
            String name = String.format("U+%04X", codePoint);

            assertThat(violations("가" + mark + "나")).as(name + " 가운데").containsExactly(BAD_CONTENT);
            assertThat(violations(mark + "가나")).as(name + " 맨 앞").containsExactly(BAD_CONTENT);
            assertThat(violations("가나" + mark)).as(name + " 맨 뒤").containsExactly(BAD_CONTENT);
        }
    }
}
