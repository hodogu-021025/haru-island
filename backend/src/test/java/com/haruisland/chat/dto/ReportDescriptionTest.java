package com.haruisland.chat.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.chat.domain.Report;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 신고 설명과 신고 처리 사유의 형식 검사를 확인한다 (specs/admin.md "신고").
 *
 * <p>앱을 띄우지 않고 검사기만 직접 돌린다. 설명은 선택이고 사유는 필수라는 차이와, 둘 다 보이지 않는 글자만 있는 글과 글자 방향을 바꾸는 문자를 막는지
 * 본다. 다른 칸은 비워 두고 보려는 칸의 오류만 골라낸다.
 */
class ReportDescriptionTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    private static final int MAX = Report.DESCRIPTION_MAX_LENGTH;
    private static final String BAD_DESCRIPTION = "신고 설명은 " + MAX + "자 이하여야 하고, 보이지 않는 문자는 쓸 수 없습니다";
    private static final String BAD_REASON = "사유를 1~500자로 입력해 주세요";

    /** 글자 방향을 바꾸는 문자 전부: U+202A~U+202E, U+2066~U+2069. */
    private static final List<Integer> DIRECTION_CONTROLS =
            List.of(0x202A, 0x202B, 0x202C, 0x202D, 0x202E, 0x2066, 0x2067, 0x2068, 0x2069);

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    /** 신고 요청의 설명 칸(선택)에서 난 오류 문구. */
    private static List<String> descriptionViolations(String description) {
        return VALIDATOR.validate(new ReportCreateRequest(null, null, null, description)).stream()
                .filter(violation -> violation.getPropertyPath().toString().equals("description"))
                .map(ConstraintViolation::getMessage)
                .toList();
    }

    /** 신고 처리 요청의 사유 칸(필수)에서 난 오류 문구. */
    private static List<String> reasonViolations(String reason) {
        return VALIDATOR.validate(new ReportResolveRequest(null, reason, null)).stream()
                .filter(violation -> violation.getPropertyPath().toString().equals("reason"))
                .map(ConstraintViolation::getMessage)
                .toList();
    }

    @Test
    @DisplayName("설명은 선택이다: 없음·빈 값·공백만은 통과한다 (엔티티가 null로 바꿔 저장한다)")
    void descriptionIsOptional() {
        assertThat(descriptionViolations(null)).isEmpty();
        assertThat(descriptionViolations("")).isEmpty();
        assertThat(descriptionViolations("   ")).isEmpty();
        assertThat(descriptionViolations("\u3000")).isEmpty();
    }

    @Test
    @DisplayName("설명은 딱 500자는 통과하고 501자는 거부한다")
    void checksMaxLength() {
        assertThat(descriptionViolations("가".repeat(MAX))).isEmpty();
        assertThat(descriptionViolations("가".repeat(MAX + 1))).containsExactly(BAD_DESCRIPTION);
    }

    @Test
    @DisplayName("설명에 줄바꿈은 받고 NUL 같은 제어 문자는 거부한다")
    void allowsLineBreaksAndRejectsControlCharacters() {
        assertThat(descriptionViolations("첫 줄\n둘째 줄")).isEmpty();
        assertThat(descriptionViolations("null\0byte")).containsExactly(BAD_DESCRIPTION);
    }

    @Test
    @DisplayName("보이지 않는 글자만 있는 설명은 선택이어도 거부한다 (strip이 빼지 않아 빈 설명이 그대로 저장된다)")
    void rejectsInvisibleOnlyDescription() {
        assertThat(descriptionViolations("\u200B")).containsExactly(BAD_DESCRIPTION);
        assertThat(descriptionViolations("\u00A0")).containsExactly(BAD_DESCRIPTION);
        assertThat(descriptionViolations("\u3164")).containsExactly(BAD_DESCRIPTION);
        assertThat(descriptionViolations("  \u00A0\u200B\uFEFF  ")).containsExactly(BAD_DESCRIPTION);
    }

    @Test
    @DisplayName("보이는 글자 사이에 섞인 보이지 않는 글자는 받는다")
    void allowsInvisibleBetweenVisible() {
        assertThat(descriptionViolations("욕을\u00A0했어요")).isEmpty();
        assertThat(descriptionViolations("👨\u200D👩\u200D👧 가족을 욕했어요")).isEmpty();
    }

    @Test
    @DisplayName("글자 방향을 바꾸는 문자는 설명과 사유 어디에 있든 거부한다")
    void rejectsDirectionControls() {
        for (int codePoint : DIRECTION_CONTROLS) {
            String mark = Character.toString(codePoint);
            String name = String.format("U+%04X", codePoint);

            assertThat(descriptionViolations("가" + mark + "나")).as(name + " 설명").containsExactly(BAD_DESCRIPTION);
            assertThat(reasonViolations("가" + mark + "나")).as(name + " 사유").containsExactly(BAD_REASON);
        }
    }

    @Test
    @DisplayName("사유는 필수다: 없음·빈 값·공백만·보이지 않는 글자만은 거부한다")
    void reasonIsRequired() {
        assertThat(reasonViolations(null)).containsExactly(BAD_REASON);
        assertThat(reasonViolations("")).containsExactly(BAD_REASON);
        assertThat(reasonViolations("   ")).containsExactly(BAD_REASON);
        assertThat(reasonViolations("\u3000")).containsExactly(BAD_REASON);
        assertThat(reasonViolations("\u3000\u200B\u00A0")).containsExactly(BAD_REASON);
    }

    @Test
    @DisplayName("보이는 글자가 있는 사유는 통과하고 501자는 거부한다")
    void acceptsOrdinaryReason() {
        assertThat(reasonViolations("욕설을 반복했습니다")).isEmpty();
        assertThat(reasonViolations("가".repeat(MAX))).isEmpty();
        assertThat(reasonViolations("가".repeat(MAX + 1))).containsExactly(BAD_REASON);
    }
}
